package com.condor.nexussoft.timeclock.scheduling;

import com.condor.nexussoft.timeclock.identity.domain.port.out.PasswordHasherPort;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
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
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Editar y eliminar asignaciones de turno: una abierta y de todos los días impedía dar el segundo
 * turno al colaborador, y no había forma de acotarla ni de quitarla.
 */
@AutoConfigureMockMvc
class ShiftAssignmentEditIT extends PostgisIntegrationTest {

    private static final String PASSWORD = "secret-123";
    private static final String URL = "/api/v1/shift-assignments";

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
    private UUID tenantId;
    private UUID adaId;
    private UUID matutino;
    private UUID vespertino;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
        suffix = tenantId.toString().substring(0, 8);
        companyCode = "AS-" + suffix;
        jdbc.update("INSERT INTO companies (id, code, name) VALUES (?, ?, 'Empresa de prueba')", tenantId, companyCode);
        jdbc.update("INSERT INTO company_settings (company_id) VALUES (?)", tenantId);
        jdbc.update("INSERT INTO company_capacity (company_id) VALUES (?)", tenantId);
        assignRole(seedUser(tenantId, "hr", "Hugo"), "HR_ADMIN");
        adaId = seedUser(tenantId, "ada", "Ada");
        assignRole(adaId, "EMPLOYEE");

        UUID schedule = UUID.randomUUID();
        jdbc.update("INSERT INTO schedules (id, tenant_id, code, name) VALUES (?, ?, 'H1', 'Horario')", schedule, tenantId);
        matutino = seedShift(schedule, "Matutino", "08:00", "16:00");
        vespertino = seedShift(schedule, "Vespertino", "14:00", "22:00");
    }

    @Test
    void acotarLaAbierta_dejaEntrarElSegundoTurno() throws Exception {
        String hr = token("hr");
        String primera = assign(hr, matutino, List.of());
        Map<String, Object> segundo = Map.of("userId", adaId, "shiftId", vespertino, "validFrom", "2027-01-04",
                "weekdays", List.of("THURSDAY", "FRIDAY"));
        send(post(URL), hr, segundo).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIFT_OVERLAP"));

        // Se empalmaría consigo misma si no se excluyera.
        send(put(URL + "/" + primera), hr, Map.of("shiftId", matutino, "validFrom", "2027-01-04",
                "weekdays", List.of("MONDAY", "TUESDAY", "WEDNESDAY")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(primera))
                .andExpect(jsonPath("$.userId").value(adaId.toString()))
                .andExpect(jsonPath("$.weekdays.length()").value(3));

        send(post(URL), hr, segundo).andExpect(status().isCreated());
        assertThat(count()).isEqualTo(2);
    }

    @Test
    void ponerFechaDeFin_dejaEntrarElSegundoTurnoDespues() throws Exception {
        String hr = token("hr");
        String primera = assign(hr, matutino, List.of());

        send(put(URL + "/" + primera), hr, Map.of("shiftId", matutino, "validFrom", "2027-01-04", "validTo", "2027-01-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo").value("2027-01-31"));

        send(post(URL), hr, Map.of("userId", adaId, "shiftId", vespertino, "validFrom", "2027-02-01"))
                .andExpect(status().isCreated());
    }

    @Test
    void editarHastaEmpalmarseConOtra_409_yNoCambia() throws Exception {
        String hr = token("hr");
        String primera = assign(hr, matutino, List.of("MONDAY"));
        assign(hr, vespertino, List.of("TUESDAY"));

        send(put(URL + "/" + primera), hr, Map.of("shiftId", matutino, "validFrom", "2027-01-04"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHIFT_OVERLAP"))
                .andExpect(jsonPath("$.detail").value(startsWith("No se guardó el cambio porque el turno se empalma con otro. "
                        + "Ada Lovelace ya tiene «Vespertino»")));
        assertThat(jdbc.queryForObject("SELECT weekdays FROM shift_assignments WHERE id = ?", Integer.class,
                UUID.fromString(primera))).isEqualTo(1);
    }

    @Test
    void eliminar_laQuita_yRepetirloDa404() throws Exception {
        String hr = token("hr");
        String id = assign(hr, matutino, List.of());

        remove(hr, id).andExpect(status().isNoContent());
        assertThat(count()).isZero();
        remove(hr, id).andExpect(status().isNotFound());
        assign(hr, vespertino, List.of());
    }

    @Test
    void otraEmpresaOSinPermiso_noLaTocan() throws Exception {
        String id = assign(token("hr"), matutino, List.of());
        String ada = token("ada");
        Map<String, Object> body = Map.of("shiftId", matutino, "validFrom", "2027-01-04");
        send(put(URL + "/" + id), ada, body).andExpect(status().isForbidden());
        remove(ada, id).andExpect(status().isForbidden());

        UUID turnoAjeno = matutino;
        seed(); // otra empresa con su propio RR. HH.
        String otherHr = token("hr");
        send(put(URL + "/" + id), otherHr, Map.of("shiftId", matutino, "validFrom", "2027-01-04"))
                .andExpect(status().isNotFound());
        remove(otherHr, id).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM shift_assignments WHERE id = ?", Integer.class,
                UUID.fromString(id))).isOne();

        // Ni se puede pasar una propia al turno de otra empresa.
        String propia = assign(otherHr, matutino, List.of());
        send(put(URL + "/" + propia), otherHr, Map.of("shiftId", turnoAjeno, "validFrom", "2027-01-04"))
                .andExpect(status().isNotFound());
    }

    private String assign(String token, UUID shift, List<String> weekdays) throws Exception {
        return json.readTree(send(post(URL), token, Map.of("userId", adaId, "shiftId", shift,
                        "validFrom", "2027-01-04", "weekdays", weekdays))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private ResultActions remove(String token, String id) throws Exception {
        return mvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM shift_assignments WHERE tenant_id = ?", Integer.class, tenantId);
    }

    private UUID seedShift(UUID schedule, String name, String start, String end) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shifts (id, tenant_id, schedule_id, name, start_time, end_time) "
                + "VALUES (?, ?, ?, ?, ?::time, ?::time)", id, tenantId, schedule, name, start, end);
        return id;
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
