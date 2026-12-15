package com.condor.nexussoft.timeclock.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.condor.nexussoft.timeclock.identity.domain.port.out.PasswordHasherPort;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Reloj ZKTeco por ADMS (V49) con seguridad, SQL y reglas de asistencia reales: el reloj solo se
 * identifica por número de serie, sus horas son locales del centro y el tipo de marca se deduce.
 */
@AutoConfigureMockMvc
class TimeClockIT extends PostgisIntegrationTest {

    private static final String PASSWORD = "secret-123";
    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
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
    private String serial;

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
        serial = "CQZ" + suffix.toUpperCase();
    }

    @Test
    void elRelojRegistraEntradaYSalida_deduciendoElTipo_ySinDuplicarAlReenviar() throws Exception {
        String admin = token();
        mvc.perform(post("/api/v1/time-clocks").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("serialNumber", serial, "name", "Entrada principal",
                                "workSiteId", siteId, "allowedIps", List.of(CLOCK_IP)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true));

        // Serie desconocida, o la correcta desde otra IP → 401 y nada más.
        mvc.perform(fromClock(get("/iclock/cdata").param("SN", "OTRO-" + suffix), CLOCK_IP))
                .andExpect(status().isUnauthorized());
        mvc.perform(fromClock(get("/iclock/cdata").param("SN", serial), "10.0.0.99"))
                .andExpect(status().isUnauthorized());

        mvc.perform(fromClock(get("/iclock/cdata").param("SN", serial).param("options", "all"), CLOCK_IP))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.startsWith("GET OPTION FROM: " + serial)));

        Instant entrada = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        Instant salida = entrada.plus(2, ChronoUnit.HOURS);
        String body = String.join("\n",
                employeeCode + "\t" + local(salida) + "\t0\t1\t0\t0",     // desordenadas a propósito
                employeeCode + "\t" + local(entrada) + "\t0\t1\t0\t0",
                "NO-EXISTE\t" + local(entrada) + "\t0\t1\t0\t0",
                "basura");
        for (int i = 0; i < 2; i++) { // el reenvío no duplica
            mvc.perform(fromClock(post("/iclock/cdata").param("SN", serial).param("table", "ATTLOG")
                            .contentType(MediaType.TEXT_PLAIN).content(body), CLOCK_IP))
                    .andExpect(status().isOk())
                    .andExpect(content().string("OK: 4"));
        }

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT event_type, status, server_time, validations_json::text AS v FROM attendance_records "
                        + "WHERE tenant_id = ? AND user_id = ? ORDER BY server_time", tenantId, employeeId);
        assertThat(rows).extracting(r -> r.get("event_type")).containsExactly("ENTRADA", "SALIDA");
        assertThat(rows).extracting(r -> r.get("status")).containsExactly("ACCEPTED", "ACCEPTED");
        assertThat(((java.sql.Timestamp) rows.get(0).get("server_time")).toInstant()).isEqualTo(entrada);
        assertThat((String) rows.get(0).get("v")).contains("TIME_CLOCK", "EVENT_TYPE_INFERRED", "timeClockId");

        // Otros tipos de datos del reloj se acusan sin hacer nada; quedó su último contacto.
        mvc.perform(fromClock(post("/iclock/cdata").param("SN", serial).param("table", "OPERLOG")
                        .contentType(MediaType.TEXT_PLAIN).content("OPLOG 4\t0\t2026-12-15 08:00:00"), CLOCK_IP))
                .andExpect(content().string("OK"));
        assertThat(jdbc.queryForObject("SELECT last_ip FROM time_clocks WHERE tenant_id = ?", String.class, tenantId))
                .isEqualTo(CLOCK_IP);
    }

    @Test
    void laSerieEsUnicaEntreEmpresas_yUnRelojInactivoNoEntra() throws Exception {
        String admin = token();
        String created = mvc.perform(post("/api/v1/time-clocks").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("serialNumber", serial, "name", "Reloj",
                                "workSiteId", siteId, "active", false))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(created).get("allowedIps")).isEmpty();
        mvc.perform(fromClock(get("/iclock/getrequest").param("SN", serial), "1.2.3.4"))
                .andExpect(status().isUnauthorized());

        String sharedSerial = serial.toLowerCase();
        seed(); // otra empresa
        mvc.perform(post("/api/v1/time-clocks").header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("serialNumber", sharedSerial, "name", "Copia",
                                "workSiteId", siteId))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_CLOCK_SERIAL_TAKEN"));
    }

    private static String local(Instant at) {
        return LOCAL.format(at.atZone(MX));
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
