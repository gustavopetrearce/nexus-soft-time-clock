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
 * departamento solo lo decide RR. HH., salvo que la empresa no use departamentos. Nadie decide lo suyo.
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
    private UUID ottoId;
    private UUID tenantId;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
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
        ottoId = seedUser(tenantId, "otto", "Otto");
        assignRole(ottoId, "EMPLOYEE");
    }

    /** Asignar un turno a todo un departamento de una vez, y todo o nada si algún id no es válido. */
    @Test
    void turnoATodoElDepartamento_deUnaVez() throws Exception {
        String hr = token("hr");
        String dep = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorIds", List.of(saraId)))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(adaId, ottoId)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/options/departments").header(HttpHeaders.AUTHORIZATION, "Bearer " + hr))
                .andExpect(jsonPath("$[0].name").value("Ventas"));
        JsonNode staff = json.readTree(mvc.perform(get("/api/v1/options/employees").param("departmentId", dep)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hr))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        List<String> ids = staff.findValuesAsText("id");
        assertThat(ids).containsExactlyInAnyOrder(adaId.toString(), ottoId.toString());

        UUID schedule = UUID.randomUUID();
        UUID shift = UUID.randomUUID();
        jdbc.update("INSERT INTO schedules (id, tenant_id, code, name) VALUES (?, ?, 'H1', 'Horario')", schedule, tenantId);
        jdbc.update("INSERT INTO shifts (id, tenant_id, schedule_id, name, start_time, end_time) "
                + "VALUES (?, ?, ?, 'Matutino', '08:00', '16:00')", shift, tenantId, schedule);
        String bulk = "/api/v1/shift-assignments/bulk";

        // Un id que no es de la empresa → 404 y no se asigna a nadie.
        send(post(bulk), hr, Map.of("userIds", List.of(adaId, UUID.randomUUID()), "shiftId", shift,
                "validFrom", "2027-01-04", "weekdays", List.of("MONDAY", "TUESDAY"))).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM shift_assignments WHERE tenant_id = ?",
                Integer.class, tenantId)).isZero();

        // Ada ya tiene vespertino lunes a viernes: se empalma lunes y martes de 14:00 a 16:00 → 409 con el
        // detalle, y no se asigna ni a Otto.
        UUID vespertino = UUID.randomUUID();
        UUID previa = UUID.randomUUID();
        jdbc.update("INSERT INTO shifts (id, tenant_id, schedule_id, name, start_time, end_time) "
                + "VALUES (?, ?, ?, 'Vespertino', '14:00', '22:00')", vespertino, tenantId, schedule);
        jdbc.update("INSERT INTO shift_assignments (id, tenant_id, user_id, shift_id, valid_from, weekdays) "
                + "VALUES (?, ?, ?, ?, '2027-01-04', 31)", previa, tenantId, adaId, vespertino);
        send(post(bulk), hr, Map.of("userIds", ids, "shiftId", shift,
                "validFrom", "2027-01-04", "weekdays", List.of("MONDAY", "TUESDAY")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHIFT_OVERLAP"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString(
                        "Ada Lovelace ya tiene «Vespertino» (14:00–22:00, desde 04/01/2027): se empalma lun, mar de 14:00 a 16:00")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM shift_assignments WHERE tenant_id = ?",
                Integer.class, tenantId)).isOne();
        jdbc.update("DELETE FROM shift_assignments WHERE id = ?", previa);

        send(post(bulk), hr, Map.of("userIds", ids, "shiftId", shift,
                "validFrom", "2027-01-04", "weekdays", List.of("MONDAY", "TUESDAY")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].weekdays[1]").value("TUESDAY"));
        assertThat(jdbc.queryForList("SELECT weekdays FROM shift_assignments WHERE tenant_id = ?",
                Integer.class, tenantId)).containsExactly(3, 3);
    }

    @Test
    void soloElSupervisorDelDepartamentoDecide_yRrhhSobreTodos() throws Exception {
        String hr = token("hr");
        String sara = token("sara");
        String sam = token("sam");

        // RR. HH. crea "Ventas" con Sara de supervisora y Ada en el personal.
        String dep = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorIds", List.of(saraId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supervisorNames[0]").value("Sara Lovelace"))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(adaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("Ada Lovelace"));

        // Nombre repetido (sin importar mayúsculas) → 409; la supervisora no puede ser parte del personal → 422.
        send(post(DEPARTMENTS), hr, Map.of("name", "ventas", "supervisorIds", List.of(samId))).andExpect(status().isConflict());
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(saraId)))
                .andExpect(status().isUnprocessableEntity());
        // Un colaborador no es candidato a supervisor (no aprueba vacaciones ni permisos) → 422.
        send(post(DEPARTMENTS), hr, Map.of("name", "Almacén", "supervisorIds", List.of(adaId)))
                .andExpect(status().isUnprocessableEntity());
        // Un supervisor no administra departamentos.
        mvc.perform(get(DEPARTMENTS).header(HttpHeaders.AUTHORIZATION, "Bearer " + sam)).andExpect(status().isForbidden());

        // Ada (Ventas) y Otto (sin departamento) piden vacaciones.
        String adaVacation = requestVacation(token("ada"), "2027-03-01", "2027-03-05");
        String ottoVacation = requestVacation(token("otto"), "2027-03-08", "2027-03-09");

        // Sam no ve ni decide la de Ada, ni la de Otto: sin departamento, solo RR. HH. (V53).
        assertThat(pendingIds(sam)).doesNotContain(ottoVacation, adaVacation);
        send(patch(VACATIONS + "/" + adaVacation + "/resolve"), sam, Map.of("resolution", "APPROVED"))
                .andExpect(status().isForbidden());
        send(patch(VACATIONS + "/" + ottoVacation + "/resolve"), sam, Map.of("resolution", "APPROVED"))
                .andExpect(status().isForbidden());
        send(patch(VACATIONS + "/" + ottoVacation + "/resolve"), hr, Map.of("resolution", "APPROVED"))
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

    /** Con dos supervisores basta uno, y nadie —ni RR. HH.— decide sus propias solicitudes (V53). */
    @Test
    void variosSupervisores_bastaUno_yNadieSeApruebaASiMismo() throws Exception {
        String hr = token("hr");
        // Sin departamentos en la empresa, cualquier aprobador decide.
        String previa = requestVacation(token("otto"), "2027-02-01", "2027-02-02");
        assertThat(pendingIds(token("sam"))).contains(previa);

        String dep = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorIds", List.of(saraId, samId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supervisorIds.length()").value(2))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(adaId))).andExpect(status().isOk());
        send(put(DEPARTMENTS + "/" + dep + "/members"), hr, Map.of("userIds", List.of(samId)))
                .andExpect(status().isUnprocessableEntity());

        String ada = requestVacation(token("ada"), "2027-03-01", "2027-03-05");
        assertThat(pendingIds(token("sara"))).contains(ada);
        send(patch(VACATIONS + "/" + ada + "/resolve"), token("sam"), Map.of("resolution", "APPROVED"))
                .andExpect(status().isOk());

        String propia = requestVacation(hr, "2027-04-05", "2027-04-06");
        send(patch(VACATIONS + "/" + propia + "/resolve"), hr, Map.of("resolution", "APPROVED"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_DECISION"));

        // Quitar a Sam lo deja sin alcance.
        send(put(DEPARTMENTS + "/" + dep), hr, Map.of("name", "Ventas", "supervisorIds", List.of(saraId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.supervisorNames.length()").value(1));
        String otra = requestVacation(token("ada"), "2027-05-03", "2027-05-04");
        assertThat(pendingIds(token("sam"))).doesNotContain(otra);
    }

    /**
     * Personal para asignar en lote: todo el activo, con su departamento actual, sin el tope de 500 de
     * los selectores; y el cambio de departamento se hace en un solo PUT.
     */
    @Test
    void candidatos_traenSuDepartamento_yElPersonalSeMueveEnLote() throws Exception {
        String hr = token("hr");
        String ventas = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorIds", List.of(saraId)))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        send(put(DEPARTMENTS + "/" + ventas + "/members"), hr, Map.of("userIds", List.of(adaId)))
                .andExpect(status().isOk());

        JsonNode candidates = json.readTree(mvc.perform(get(DEPARTMENTS + "/candidates")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + hr))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode ada = null;
        for (JsonNode c : candidates) {
            if (c.get("id").asText().equals(adaId.toString())) ada = c;
        }
        assertThat(ada).isNotNull();
        assertThat(ada.get("departmentName").asText()).isEqualTo("Ventas");
        assertThat(candidates.findValuesAsText("id")).contains(ottoId.toString(), saraId.toString());

        String almacen = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Almacén", "supervisorIds", List.of(samId)))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        send(put(DEPARTMENTS + "/" + almacen + "/members"), hr, Map.of("userIds", List.of(adaId, ottoId)))
                .andExpect(status().isOk());
        mvc.perform(get(DEPARTMENTS + "/" + ventas).header(HttpHeaders.AUTHORIZATION, "Bearer " + hr))
                .andExpect(jsonPath("$.memberCount").value(0));

        mvc.perform(get(DEPARTMENTS + "/candidates").header(HttpHeaders.AUTHORIZATION, "Bearer " + token("ada")))
                .andExpect(status().isForbidden());
    }

    @Test
    void otraEmpresaNoVeElDepartamento() throws Exception {
        String hr = token("hr");
        String dep = json.readTree(send(post(DEPARTMENTS), hr, Map.of("name", "Ventas", "supervisorIds", List.of(saraId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        UUID ada = adaId;
        seed(); // otra empresa con su propio RR. HH.
        String otherHr = token("hr");
        JsonNode candidates = json.readTree(mvc.perform(get(DEPARTMENTS + "/candidates")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherHr))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(candidates.findValuesAsText("id")).contains(adaId.toString()).doesNotContain(ada.toString());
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
