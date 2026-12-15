package com.condor.nexussoft.timeclock.hr;

import com.condor.nexussoft.timeclock.identity.domain.port.out.PasswordHasherPort;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Permisos con la seguridad y el SQL reales (V32, V36, V40): el personal solo registra
 * incapacidades, los demás permisos los solicita el colaborador y los resuelve quien aprueba
 * vacaciones; solo RR. HH. decide el goce de sueldo y el colaborador ve sus permisos.
 */
@AutoConfigureMockMvc
class PermitIT extends PostgisIntegrationTest {

    private static final String PASSWORD = "secret-123";
    private static final String URL = "/api/v1/permits";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordHasherPort passwordHasher;

    private String companyCode;
    private String suffix;
    private UUID employeeId;

    @BeforeEach
    void seed() {
        UUID tenantId = UUID.randomUUID();
        suffix = tenantId.toString().substring(0, 8);
        companyCode = "PM-" + suffix;
        jdbc.update("INSERT INTO companies (id, code, name) VALUES (?, ?, 'Empresa de prueba')", tenantId, companyCode);
        jdbc.update("INSERT INTO company_settings (company_id) VALUES (?)", tenantId);
        jdbc.update("INSERT INTO company_capacity (company_id) VALUES (?)", tenantId);

        assignRole(seedUser(tenantId, "sup", "Sara", "SUP-" + suffix), "SUPERVISOR");
        assignRole(seedUser(tenantId, "hr", "Hugo", "HR-" + suffix), "HR_ADMIN");
        employeeId = seedUser(tenantId, "emp", "Ada", "EMP-" + suffix);
        assignRole(employeeId, "EMPLOYEE");
    }

    @Test
    void personalRegistraSoloIncapacidades_rrhhDecideGoce_yElReporteLasMuestra() throws Exception {
        String sup = token("sup");
        String hr = token("hr");

        // RR. HH. registra una incapacidad; nace aprobada y pendiente de goce.
        JsonNode created = json.readTree(mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + hr)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "userId", employeeId.toString(), "type", "ABSENCE", "reason", "INCAPACIDAD",
                                "startDate", "2026-11-16", "endDate", "2026-11-20"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.payStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.days").value(5))
                .andExpect(jsonPath("$.userName").value("Ada Lovelace"))
                .andExpect(jsonPath("$.grantedByName").value("Hugo Lovelace"))
                .andExpect(jsonPath("$.requestedByEmployee").value(false))
                .andReturn().getResponse().getContentAsString());
        String id = created.get("id").asText();

        // V40: el personal ya no registra otros permisos (los solicita el colaborador).
        for (String token : new String[] {sup, hr}) {
            mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "userId", employeeId.toString(), "type", "LATE_ARRIVAL", "reason", "PERSONAL",
                                    "startDate", "2026-11-23", "timeAt", "10:00"))))
                    .andExpect(status().isBadRequest());
        }

        // El supervisor no puede decidir el goce, ni en el alta ni después.
        mvc.perform(patch(URL + "/" + id + "/pay").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payStatus\":\"WITH_PAY\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "userId", employeeId.toString(), "type", "ABSENCE", "reason", "INCAPACIDAD",
                                "startDate", "2026-11-30", "payStatus", "WITH_PAY"))))
                .andExpect(status().isForbidden());

        // Traslape con otra incapacidad aprobada → 409.
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + hr)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "userId", employeeId.toString(), "type", "ABSENCE", "reason", "INCAPACIDAD",
                                "startDate", "2026-11-18", "endDate", "2026-11-18"))))
                .andExpect(status().isConflict());

        mvc.perform(patch(URL + "/" + id + "/pay").header(HttpHeaders.AUTHORIZATION, "Bearer " + hr)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payStatus\":\"WITH_PAY\",\"note\":\"IMSS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payStatus").value("WITH_PAY"))
                .andExpect(jsonPath("$.payDecidedByName").value("Hugo Lovelace"));

        // Un permiso que solicitó el colaborador y aprobó el supervisor no aparece en incapacidades.
        String emp = token("emp");
        String early = json.readTree(mvc.perform(post("/api/v1/me/permits").header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "type", "EARLY_DEPARTURE", "reason", "TRAMITE",
                                "startDate", "2026-11-24", "timeAt", "15:30", "notes", "trámite en el SAT"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        mvc.perform(patch(URL + "/" + early + "/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"APPROVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch(URL + "/" + early + "/pay").header(HttpHeaders.AUTHORIZATION, "Bearer " + hr)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payStatus\":\"WITHOUT_PAY\"}"))
                .andExpect(status().isOk());

        mvc.perform(get(URL + "/incapacities").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].payStatus").value("WITH_PAY"));

        // Bandeja: filtro por goce y búsqueda por número de empleado.
        mvc.perform(get(URL).param("payStatus", "WITHOUT_PAY").param("search", "emp-" + suffix)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("EARLY_DEPARTURE"));

        // Cancelar es definitivo.
        mvc.perform(patch(URL + "/" + id + "/cancel").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"alta médica\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(patch(URL + "/" + id + "/cancel").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup))
                .andExpect(status().isConflict());

        // El colaborador ve los suyos, pero no la bandeja.
        String mine = mvc.perform(get("/api/v1/me/permits").header(HttpHeaders.AUTHORIZATION, "Bearer " + emp))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(mine)).hasSize(2);
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp))
                .andExpect(status().isForbidden());
    }

    /** V40: el colaborador solicita sus permisos como las vacaciones; el supervisor los resuelve. */
    @Test
    void colaboradorSolicitaPermiso_supervisorAprueba_yLasIncapacidadesNoSeSolicitan() throws Exception {
        String emp = token("emp");
        String sup = token("sup");
        String me = "/api/v1/me/permits";

        // Sin observaciones → 400; las incapacidades no se solicitan → 400.
        mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ABSENCE\",\"reason\":\"PERSONAL\",\"startDate\":\"2026-11-16\",\"notes\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("type", "ABSENCE", "reason", "INCAPACIDAD",
                                "startDate", "2026-11-16", "notes", "gripe"))))
                .andExpect(status().isBadRequest());

        JsonNode req = json.readTree(mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "type", "ABSENCE", "reason", "FAMILIAR",
                                "startDate", "2026-11-16", "endDate", "2026-11-17",
                                "notes", "Boda de mi hermana"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.reason").value("FAMILIAR"))
                .andExpect(jsonPath("$.days").value(2))
                .andExpect(jsonPath("$.requestedByEmployee").value(true))
                .andExpect(jsonPath("$.grantedByName").doesNotExist())
                .andReturn().getResponse().getContentAsString());
        String id = req.get("id").asText();

        // Otra falta que se traslapa con la pendiente → 409; una entrada tarde ese día sí se admite.
        mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("type", "ABSENCE", "reason", "PERSONAL",
                                "startDate", "2026-11-17", "notes", "otra"))))
                .andExpect(status().isConflict());
        mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("type", "LATE_ARRIVAL", "reason", "MEDICO",
                                "startDate", "2026-11-18", "timeAt", "10:30", "notes", "cita médica"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.timeAt").value("10:30:00"))
                .andExpect(jsonPath("$.endDate").value("2026-11-18"));

        // Pendiente: no se decide goce ni se cancela; el colaborador no puede resolverla.
        mvc.perform(patch(URL + "/" + id + "/pay").header(HttpHeaders.AUTHORIZATION, "Bearer " + token("hr"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payStatus\":\"WITH_PAY\"}"))
                .andExpect(status().isConflict());
        mvc.perform(patch(URL + "/" + id + "/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"APPROVED\"}"))
                .andExpect(status().isForbidden());

        // La bandeja filtra por pendientes.
        mvc.perform(get(URL).param("status", "PENDING").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mvc.perform(patch(URL + "/" + id + "/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolution\":\"APPROVED\",\"note\":\"Que te vaya bien\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.grantedByName").value("Sara Lovelace"))
                .andExpect(jsonPath("$.resolvedByName").value("Sara Lovelace"))
                .andExpect(jsonPath("$.resolutionNote").value("Que te vaya bien"));
        mvc.perform(patch(URL + "/" + id + "/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"REJECTED\"}"))
                .andExpect(status().isConflict());

        // Una solicitud rechazada queda REJECTED y fuera del traslape.
        String second = json.readTree(mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("type", "ABSENCE", "reason", "PERSONAL",
                                "startDate", "2026-11-25", "notes", "mudanza"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        mvc.perform(patch(URL + "/" + second + "/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"REJECTED\",\"note\":\"cierre de mes\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // Cada decisión llega a la bandeja del colaborador, la más reciente primero; al abrirla se leen.
        String inbox = "/api/v1/notifications/me";
        mvc.perform(get(inbox + "/unread-count").header(HttpHeaders.AUTHORIZATION, "Bearer " + emp))
                .andExpect(jsonPath("$.count").value(2));
        mvc.perform(get(inbox).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp))
                .andExpect(jsonPath("$.content[0].type").value("PERMIT_REJECTED"))
                .andExpect(jsonPath("$.content[0].body").value("Tu permiso del 25/11/2026 fue rechazado. Nota: cierre de mes"))
                .andExpect(jsonPath("$.content[1].type").value("PERMIT_APPROVED"));
        mvc.perform(post(inbox + "/read").header(HttpHeaders.AUTHORIZATION, "Bearer " + emp))
                .andExpect(status().isNoContent());
        mvc.perform(get(inbox + "/unread-count").header(HttpHeaders.AUTHORIZATION, "Bearer " + emp))
                .andExpect(jsonPath("$.count").value(0));
        // Al supervisor solo le llegan las solicitudes nuevas para revisar, no las decisiones del colaborador.
        mvc.perform(get(inbox).header(HttpHeaders.AUTHORIZATION, "Bearer " + sup))
                .andExpect(jsonPath("$.content[*].type", everyItem(is("PERMIT_REQUESTED"))));

        mvc.perform(post(me).header(HttpHeaders.AUTHORIZATION, "Bearer " + emp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("type", "ABSENCE", "reason", "PERSONAL",
                                "startDate", "2026-11-25", "notes", "mudanza, otra fecha no puedo"))))
                .andExpect(status().isCreated());

        // Nada de esto es una incapacidad.
        mvc.perform(get(URL + "/incapacities").header(HttpHeaders.AUTHORIZATION, "Bearer " + sup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private UUID seedUser(UUID tenant, String alias, String firstName, String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, employee_code) "
                        + "VALUES (?, ?, ?, ?, ?, 'Lovelace', ?)",
                id, tenant, alias + "-" + suffix + "@example.com", passwordHasher.hash(PASSWORD), firstName, code);
        return id;
    }

    private void assignRole(UUID userId, String role) {
        UUID roleId = jdbc.queryForObject(
                "SELECT id FROM roles WHERE tenant_id IS NULL AND code = ?", UUID.class, role);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, roleId);
    }

    private String token(String alias) throws Exception {
        String body = json.writeValueAsString(Map.of(
                "email", alias + "-" + suffix + "@example.com", "password", PASSWORD, "companyCode", companyCode));
        String response = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }
}
