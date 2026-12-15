package com.condor.nexussoft.timeclock.organization;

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
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Departamentos (V46) con la seguridad y el SQL reales: RR. HH. los administra, y solo el
 * supervisor del departamento ve y decide las vacaciones y permisos de su personal. Quien no tiene
 * departamento lo sigue decidiendo cualquier aprobador; RR. HH. decide sobre todos.
 */
@AutoConfigureMockMvc
class DepartmentIT extends PostgisIntegrationTest {

    private static final String PASSWORD = "secret-123";
    private static final String DEPARTMENTS = "/api/v1/departments";
    private static final String VACATIONS = "/api/v1/vacations/requests";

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
    private UUID saraId;
    private UUID samId;
    private UUID adaId;

    @BeforeEach
    void seed() {
        UUID tenantId = UUID.randomUUID();
        suffix = tenantId.toString().substring(0, 8);
        companyCode = "DP-" + suffix;
        jdbc.update("INSERT INTO companies (id, code, name) VALUES (?, ?, 'Empresa de prueba')", tenantId, companyCode);
        jdbc.update("INSERT INTO company_settings (company_id) VALUES (?)", tenantId);
        jdbc.update("INSERT INTO company_capacity (company_id) VALUES (?)", tenantId);

        assignRole(seedUser(tenantId, "hr", "Hugo"), "HR_ADMIN");
        saraId = seedUser(tenantId, "sara", "Sara");
        assignRole(saraId, "SUPERVISOR");
        samId = seedUser(tenantId, "sam", "Sam");
        assignRole(samId, "SUPERVISOR");
        adaId = seedUser(tenantId, "ada", "Ada");
        assignRole(adaId, "EMPLOYEE");
        assignRole(seedUser(tenantId, "otto", "Otto"), "EMPLOYEE");
    }

    @Test
    void soloElSupervisorDelDepartamentoDecide_yRrhhSobreTodos() throws Exception {
        String hr = token("hr");
        String sara = token("sara");
        String sam = token("sam");

        // RR. HH. crea "Ventas" con Sara de supervisora y Ada en el personal.
        String dep = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorId", saraId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supervisorName").value("Sara Lovelace"))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(adaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("Ada Lovelace"));

        // Nombre repetido (sin importar mayúsculas) → 409; la supervisora no puede ser parte del personal → 422.
        send(post(DEPARTMENTS), hr, Map.of("name", "ventas", "supervisorId", samId)).andExpect(status().isConflict());
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(saraId)))
                .andExpect(status().isUnprocessableEntity());
        // Un colaborador no es candidato a supervisor (no aprueba vacaciones ni permisos) → 422.
        send(post(DEPARTMENTS), hr, Map.of("name", "Almacén", "supervisorId", adaId))
                .andExpect(status().isUnprocessableEntity());
        // Un supervisor no administra departamentos.
        mvc.perform(get(DEPARTMENTS).header(HttpHeaders.AUTHORIZATION, "Bearer " + sam)).andExpect(status().isForbidden());

        // Ada (Ventas) y Otto (sin departamento) piden vacaciones.
        String adaVacation = requestVacation(token("ada"), "2027-03-01", "2027-03-05");
        String ottoVacation = requestVacation(token("otto"), "2027-03-08", "2027-03-09");

        // Sam no ve la de Ada ni puede decidirla; sí la de Otto.
        assertThat(pendingIds(sam)).contains(ottoVacation).doesNotContain(adaVacation);
        send(patch(VACATIONS + "/" + adaVacation + "/resolve"), sam, Map.of("resolution", "APPROVED"))
                .andExpect(status().isForbidden());
        send(patch(VACATIONS + "/" + ottoVacation + "/resolve"), sam, Map.of("resolution", "APPROVED"))
                .andExpect(status().isOk());

        // Sara ve y aprueba la de Ada; RR. HH. ve todas.
        assertThat(pendingIds(sara)).contains(adaVacation);
        assertThat(pendingIds(hr)).contains(adaVacation);
        send(patch(VACATIONS + "/" + adaVacation + "/resolve"), sara, Map.of("resolution", "APPROVED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // Permisos: igual. Sam no decide el de Ada; Sara sí.
        String permit = json.readTree(send(post("/api/v1/me/permits"), token("ada"), Map.of(
                        "type", "EARLY_DEPARTURE", "reason", "TRAMITE",
                        "startDate", "2027-03-10", "timeAt", "15:30", "notes", "trámite"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        String samPermits = mvc.perform(get("/api/v1/permits").header(HttpHeaders.AUTHORIZATION, "Bearer " + sam))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(samPermits).doesNotContain(permit);
        send(patch("/api/v1/permits/" + permit + "/resolve"), sam, Map.of("resolution", "APPROVED"))
                .andExpect(status().isForbidden());
        send(patch("/api/v1/permits/" + permit + "/resolve"), sara, Map.of("resolution", "APPROVED"))
                .andExpect(status().isOk());
    }

    @Test
    void otraEmpresaNoVeElDepartamento() throws Exception {
        String hr = token("hr");
        String dep = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorId", saraId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        seed(); // otra empresa con su propio RR. HH.
        String otherHr = token("hr");
        mvc.perform(get(DEPARTMENTS + "/" + dep).header(HttpHeaders.AUTHORIZATION, "Bearer " + otherHr))
                .andExpect(status().isNotFound());
        send(put(DEPARTMENTS + "/" + dep + "/members"), otherHr, Map.of("userIds", List.of(adaId)))
                .andExpect(status().isNotFound());
    }

    private String requestVacation(String token, String start, String end) throws Exception {
        return json.readTree(send(post(VACATIONS), token, Map.of("startDate", start, "endDate", end))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private List<String> pendingIds(String token) throws Exception {
        JsonNode page = json.readTree(mvc.perform(get(VACATIONS).param("status", "PENDING")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        return page.get("content").findValuesAsText("id");
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                               String token, Object body) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private UUID seedUser(UUID tenant, String alias, String firstName) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, employee_code) "
                        + "VALUES (?, ?, ?, ?, ?, 'Lovelace', ?)",
                id, tenant, alias + "-" + suffix + "@example.com", passwordHasher.hash(PASSWORD), firstName,
                alias.toUpperCase() + "-" + suffix);
        return id;
    }

    private void assignRole(UUID userId, String role) {
        UUID roleId = jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id IS NULL AND code = ?", UUID.class, role);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, roleId);
    }

    private String token(String alias) throws Exception {
        String body = json.writeValueAsString(Map.of(
                "email", alias + "-" + suffix + "@example.com", "password", PASSWORD, "companyCode", companyCode));
        String response = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }
}
