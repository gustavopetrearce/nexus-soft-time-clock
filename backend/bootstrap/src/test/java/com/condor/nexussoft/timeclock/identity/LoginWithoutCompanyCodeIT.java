package com.condor.nexussoft.timeclock.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.condor.nexussoft.timeclock.identity.domain.port.out.PasswordHasherPort;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Un usuario con correo personal (no del dominio de su empresa) entra sin escribir el código de
 * empresa: a la única empresa activa con ese correo o, si está en varias, a la única cuya contraseña
 * coincide. Con la misma contraseña en varias hace falta el código.
 */
@AutoConfigureMockMvc
class LoginWithoutCompanyCodeIT extends PostgisIntegrationTest {

    private static final String PASSWORD = "secret-123";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordHasherPort passwordHasher;

    @Test
    void correoPersonalEnUnaSolaEmpresa_entraSinCodigo() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "ana-" + suffix + "@gmail.com";
        user(company("A-" + suffix, "ACTIVE"), email, PASSWORD);

        login(email, PASSWORD, null).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
        login(email, "otra-clave", null).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        // El mismo correo en una empresa suspendida no estorba.
        user(company("B-" + suffix, "SUSPENDED"), email, PASSWORD);
        login(email, PASSWORD, null).andExpect(status().isOk());
    }

    @Test
    void enVariasEmpresas_entraALaQueCoincideLaContrasena_yConLaMismaPideElCodigo() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "luis-" + suffix + "@gmail.com";
        UUID a = company("A-" + suffix, "ACTIVE");
        UUID c = company("C-" + suffix, "ACTIVE");
        UUID inA = user(a, email, PASSWORD);
        UUID inC = user(c, email, "clave-de-c-456");

        login(email, "clave-de-c-456", null).andExpect(status().isOk());
        assertThat(sessions(inC)).isEqualTo(1);
        assertThat(sessions(inA)).isZero();

        // Contraseña equivocada: el intento cuenta en las dos cuentas.
        login(email, "nada-que-ver", null).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(failedCount(inA)).isEqualTo(1);
        assertThat(failedCount(inC)).isEqualTo(1);

        // Misma contraseña en las dos: es ambiguo y hace falta el código, sin contar como fallo.
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwordHasher.hash(PASSWORD), inC);
        login(email, PASSWORD, null).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(failedCount(inA)).isEqualTo(1);
        login(email, PASSWORD, "A-" + suffix).andExpect(status().isOk());
    }

    private Integer failedCount(UUID userId) {
        return jdbc.queryForObject("SELECT failed_login_count FROM users WHERE id = ?", Integer.class, userId);
    }

    private Integer sessions(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id = ?", Integer.class, userId);
    }

    private ResultActions login(String email, String password, String companyCode) throws Exception {
        Map<String, String> body = companyCode == null
                ? Map.of("email", email, "password", password)
                : Map.of("email", email, "password", password, "companyCode", companyCode);
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private UUID company(String code, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO companies (id, code, name, timezone, status) VALUES (?, ?, 'Empresa', 'America/Mexico_City', ?)",
                id, code, status);
        jdbc.update("INSERT INTO company_settings (company_id) VALUES (?)", id);
        jdbc.update("INSERT INTO company_capacity (company_id) VALUES (?)", id);
        return id;
    }

    private UUID user(UUID tenantId, String email, String password) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) "
                + "VALUES (?, ?, ?, ?, 'Ana', 'Pérez')", id, tenantId, email, passwordHasher.hash(password));
        UUID roleId = jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id IS NULL AND code = 'EMPLOYEE'", UUID.class);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", id, roleId);
        return id;
    }
}
