package com.condor.nexussoft.timeclock.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.condor.nexussoft.timeclock.identity.domain.port.out.PasswordHasherPort;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Reloj Hikvision por ISAPI "HTTP Listening" (V49) con seguridad, SQL y reglas de asistencia
 * reales: el reloj solo se identifica por la clave de su URL y el tipo de marca se deduce.
 */
@AutoConfigureMockMvc
class TimeClockIT extends PostgisIntegrationTest {

    private static final String PASSWORD = "secret-123";
    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter ISAPI = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private static final String CLOCK_IP = "10.0.0.5";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordHasherPort passwordHasher;

    private UUID tenantId;
    private String suffix;
    private String companyCode;
    private UUID employeeId;
    private String employeeCode;
    private UUID siteId;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
        suffix = tenantId.toString().substring(0, 8);
        companyCode = "TC-" + suffix;
        jdbc.update("INSERT INTO companies (id, code, name, timezone) VALUES (?, ?, 'Empresa', 'America/Mexico_City')",
                tenantId, companyCode);
        jdbc.update("INSERT INTO company_settings (company_id) VALUES (?)", tenantId);
        jdbc.update("INSERT INTO company_capacity (company_id) VALUES (?)", tenantId);
        assignRole(seedUser("admin", null), "COMPANY_ADMIN");
        employeeCode = "EMP-" + suffix;
        employeeId = seedUser("emp", employeeCode);
        assignRole(employeeId, "EMPLOYEE");
        siteId = UUID.randomUUID();
        jdbc.update("INSERT INTO work_sites (id, tenant_id, code, name, location) "
                + "VALUES (?, ?, ?, 'Planta', ST_SetSRID(ST_MakePoint(-99.13, 19.43), 4326)::geography)",
                siteId, tenantId, "S-" + suffix);
    }

    @Test
    void elRelojRegistraEntradaYSalida_deduciendoElTipo_ySinDuplicarAlReenviar() throws Exception {
        String admin = token();
        JsonNode created = createClock(admin, List.of(CLOCK_IP));
        String path = created.get("eventPath").asText();
        assertThat(path).startsWith("/api/v1/clock-events/").hasSizeGreaterThan(50);
        assertThat(jdbc.queryForObject("SELECT token_hash FROM time_clocks WHERE tenant_id = ?", String.class, tenantId))
                .doesNotContain(path.substring(path.lastIndexOf('/') + 1)); // solo el hash

        Instant entrada = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        Instant salida = entrada.plus(2, ChronoUnit.HOURS);

        // Clave equivocada, o la correcta desde otra IP → 401.
        mvc.perform(fromClock(post("/api/v1/clock-events/" + "x".repeat(43)), CLOCK_IP)
                        .contentType(MediaType.APPLICATION_JSON).content(event(entrada, 1, "undefined")))
                .andExpect(status().isUnauthorized());
        mvc.perform(fromClock(post(path), "10.0.0.99").contentType(MediaType.APPLICATION_JSON)
                        .content(event(entrada, 1, "undefined")))
                .andExpect(status().isUnauthorized());

        // Entrada en JSON, dos veces (el reloj reintenta): una sola marca.
        for (int i = 0; i < 2; i++) {
            mvc.perform(fromClock(post(path), CLOCK_IP).contentType(MediaType.APPLICATION_JSON)
                            .content(event(entrada, 1, "undefined")))
                    .andExpect(status().isOk());
        }
        // Latido u otro evento sin persona: se acusa y no registra nada.
        mvc.perform(fromClock(post(path), CLOCK_IP).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventType\":\"heartBeat\",\"dateTime\":\"" + ISAPI.format(salida.atZone(MX)) + "\"}"))
                .andExpect(status().isOk());
        // Salida en multipart con foto, como lo manda el reloj al capturar la imagen.
        MockPart log = new MockPart("event_log", event(salida, 2, "checkOut").getBytes(StandardCharsets.UTF_8));
        log.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        MockPart foto = new MockPart("Picture", "cara.jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2});
        foto.getHeaders().setContentType(MediaType.IMAGE_JPEG);
        mvc.perform(fromClock(multipart(path).part(log, foto), CLOCK_IP)).andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT event_type, status, server_time, validations_json::text AS v FROM attendance_records "
                        + "WHERE tenant_id = ? AND user_id = ? ORDER BY server_time", tenantId, employeeId);
        assertThat(rows).extracting(r -> r.get("event_type")).containsExactly("ENTRADA", "SALIDA");
        assertThat(rows).extracting(r -> r.get("status")).containsExactly("ACCEPTED", "ACCEPTED");
        assertThat(((java.sql.Timestamp) rows.get(0).get("server_time")).toInstant()).isEqualTo(entrada);
        assertThat((String) rows.get(0).get("v")).contains("TIME_CLOCK", "EVENT_TYPE_INFERRED", "timeClockId");
        assertThat(jdbc.queryForObject("SELECT last_ip FROM time_clocks WHERE tenant_id = ?", String.class, tenantId))
                .isEqualTo(CLOCK_IP);

        // Renovar la clave: la vieja deja de valer.
        String id = created.get("clock").get("id").asText();
        String newPath = json.readTree(mvc.perform(post("/api/v1/time-clocks/" + id + "/rotate-token")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("eventPath").asText();
        assertThat(newPath).isNotEqualTo(path);
        mvc.perform(fromClock(post(path), CLOCK_IP).contentType(MediaType.APPLICATION_JSON)
                        .content(event(salida, 3, "undefined")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void relojInactivoNoEntra_yOtraEmpresaNoLoVe() throws Exception {
        String admin = token();
        JsonNode created = json.readTree(mvc.perform(post("/api/v1/time-clocks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Reloj", "workSiteId", siteId, "active", false))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(created.get("clock").get("allowedIps")).isEmpty();
        mvc.perform(fromClock(post(created.get("eventPath").asText()), "1.2.3.4").contentType(MediaType.APPLICATION_JSON)
                        .content(event(Instant.now(), 1, "undefined")))
                .andExpect(status().isUnauthorized());

        String id = created.get("clock").get("id").asText();
        UUID otherSite = siteId;
        seed(); // otra empresa con su propio administrador
        String other = token();
        mvc.perform(get("/api/v1/time-clocks").header(HttpHeaders.AUTHORIZATION, "Bearer " + other))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(put("/api/v1/time-clocks/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "X", "workSiteId", siteId))))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/time-clocks").header(HttpHeaders.AUTHORIZATION, "Bearer " + other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "X", "workSiteId", otherSite))))
                .andExpect(status().isUnprocessableEntity()); // centro de otra empresa
    }

    /** Evento como lo manda el "HTTP Listening" de un terminal Hikvision (MinMoe). */
    private String event(Instant at, int serialNo, String attendanceStatus) {
        return """
                {"ipAddress":"10.0.0.5","portNo":80,"protocol":"HTTP","macAddress":"bc:5e:33:00:00:01","channelID":1,
                 "dateTime":"%s","activePostCount":1,"eventType":"AccessControllerEvent","eventState":"active",
                 "eventDescription":"Access Controller Event",
                 "AccessControllerEvent":{"deviceName":"Access Controller","majorEventType":5,"subEventType":75,
                   "name":"Ada","cardReaderNo":1,"employeeNoString":"%s","serialNo":%d,"userType":"normal",
                   "currentVerifyMode":"cardOrFaceOrFp","attendanceStatus":"%s","mask":"no","picturesNumber":1}}
                """.formatted(ISAPI.format(at.atZone(MX)), employeeCode, serialNo, attendanceStatus);
    }

    private JsonNode createClock(String admin, List<String> ips) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/time-clocks").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Entrada principal", "workSiteId", siteId,
                                "allowedIps", ips))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clock.active").value(true))
                .andReturn().getResponse().getContentAsString());
    }

    private static MockHttpServletRequestBuilder fromClock(MockHttpServletRequestBuilder req, String ip) {
        return req.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
    }

    private UUID seedUser(String alias, String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, employee_code) "
                        + "VALUES (?, ?, ?, ?, 'Ada', 'Lovelace', ?)",
                id, tenantId, alias + "-" + suffix + "@example.com", passwordHasher.hash(PASSWORD), code);
        return id;
    }

    private void assignRole(UUID userId, String role) {
        UUID roleId = jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id IS NULL AND code = ?", UUID.class, role);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, roleId);
    }

    private String token() throws Exception {
        String body = json.writeValueAsString(Map.of(
                "email", "admin-" + suffix + "@example.com", "password", PASSWORD, "companyCode", companyCode));
        return json.readTree(mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("accessToken").asText();
    }
}
