package com.condor.nexussoft.timeclock.notifications;

import com.condor.nexussoft.timeclock.hr.domain.PermitReason;
import com.condor.nexussoft.timeclock.hr.domain.PermitType;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase;
import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.notifications.domain.port.in.NotificationUseCase;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.RecipientDirectoryPort;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Avisos a aprobadores y colaboradores, con el SQL real (roles, ámbito de centros, bandeja). */
class NotificationsIT extends PostgisIntegrationTest {

    private static final LocalDate DIA = LocalDate.of(2026, 9, 7);

    @Autowired private PermitUseCase permits;
    @Autowired private NotificationUseCase notifications;
    @Autowired private RecipientDirectoryPort directory;
    @Autowired private JdbcTemplate jdbc;

    private UUID tenant;
    private UUID admin;
    private UUID supervisorPlanta;
    private UUID supervisorBodega;
    private UUID ada;
    private UUID planta;
    private UUID bodega;

    @BeforeEach
    void seed() {
        tenant = UUID.randomUUID();
        String suffix = tenant.toString().substring(0, 8);
        jdbc.update("INSERT INTO companies (id, code, name) VALUES (?, ?, 'Empresa')", tenant, "NT-" + suffix);
        planta = site("Planta");
        bodega = site("Bodega");
        admin = user("Ana", "Admin", "COMPANY_ADMIN");
        supervisorPlanta = user("Sara", "Planta", "SUPERVISOR");
        supervisorBodega = user("Beto", "Bodega", "SUPERVISOR");
        ada = user("Ada", "Lovelace", "EMPLOYEE");
        jdbc.update("INSERT INTO user_work_site_scope (user_id, work_site_id, tenant_id) VALUES (?, ?, ?)",
                supervisorPlanta, planta, tenant);
        jdbc.update("INSERT INTO user_work_site_scope (user_id, work_site_id, tenant_id) VALUES (?, ?, ?)",
                supervisorBodega, bodega, tenant);
    }

    @Test
    void destinatarios_porPermisoYAmbitoDeCentro() {
        assertThat(directory.holdersOf(tenant, "attendance:read", planta, ada))
                .containsExactlyInAnyOrder(admin, supervisorPlanta);
        assertThat(directory.holdersOf(tenant, "permit:manage", null, admin))
                .containsExactlyInAnyOrder(supervisorPlanta, supervisorBodega);
        assertThat(directory.holdersOf(tenant, "permit:manage", null, null)).doesNotContain(ada);
    }

    @Test
    void solicitudDePermiso_llegaALosAprobadores_yLaResolucionAlColaborador() {
        var permit = permits.request(new PermitUseCase.RequestCommand(tenant, ada, PermitType.LATE_ARRIVAL,
                PermitReason.FAMILIAR, DIA, DIA, LocalTime.of(10, 0), "Junta escolar"));

        assertThat(inbox(admin)).singleElement().satisfies(n -> {
            assertThat(n.type()).isEqualTo("PERMIT_REQUESTED");
            assertThat(n.body()).contains("Ada Lovelace", "entrada tarde por asunto familiar");
            assertThat(n.link()).isEqualTo("/permits");
            assertThat(n.read()).isFalse();
        });
        assertThat(inbox(supervisorBodega)).hasSize(1);
        assertThat(inbox(ada)).isEmpty();

        permits.resolve(new PermitUseCase.ResolveCommand(tenant, permit.id(), admin, true, "Adelante"));
        assertThat(inbox(ada)).singleElement().satisfies(n -> {
            assertThat(n.type()).isEqualTo("PERMIT_APPROVED");
            assertThat(n.body()).contains("fue aprobado", "Nota: Adelante");
        });
    }

    @Test
    void bandeja_cuentaYMarcaLeidas() {
        permits.request(new PermitUseCase.RequestCommand(tenant, ada, PermitType.ABSENCE,
                PermitReason.MEDICO, DIA, DIA, null, "Consulta"));
        permits.request(new PermitUseCase.RequestCommand(tenant, ada, PermitType.EARLY_DEPARTURE,
                PermitReason.TRAMITE, DIA.plusDays(1), DIA.plusDays(1), LocalTime.of(16, 0), "Banco"));

        assertThat(notifications.unreadCount(tenant, admin)).isEqualTo(2);
        UUID first = inbox(admin).get(0).id();
        assertThat(notifications.markRead(tenant, ada, first)).as("solo el dueño la marca").isFalse();
        assertThat(notifications.markRead(tenant, admin, first)).isTrue();
        assertThat(notifications.unreadCount(tenant, admin)).isEqualTo(1);
        assertThat(notifications.markAllRead(tenant, admin)).isEqualTo(1);
        assertThat(notifications.unreadCount(tenant, admin)).isZero();
    }

    @Test
    void registroSospechoso_soloAvisaALaSupervisionDeSuCentro_yNoSeRepite() {
        UUID record = UUID.randomUUID();
        jdbc.update("INSERT INTO attendance_records (id, tenant_id, server_time, user_id, work_site_id, event_type, "
                        + "status, location, gps_accuracy_m, operation_uuid, source) VALUES (?, ?, now(), ?, ?, "
                        + "'ENTRADA', 'REJECTED', ST_SetSRID(ST_MakePoint(-99.13, 19.43), 4326)::geography, 10, ?, 'ONLINE')",
                record, tenant, ada, planta, UUID.randomUUID());

        notifications.onAttendanceRejected(tenant, record, ada, "FRAUD_MOCK_LOCATION");
        notifications.onAttendanceRejected(tenant, record, ada, "FRAUD_MOCK_LOCATION");

        assertThat(inbox(supervisorPlanta)).singleElement()
                .satisfies(n -> assertThat(n.type()).isEqualTo("ATTENDANCE_SUSPICIOUS"));
        assertThat(inbox(admin)).hasSize(1);
        assertThat(inbox(supervisorBodega)).isEmpty();
        assertThat(inbox(ada)).hasSize(2);
    }

    private List<Notification> inbox(UUID userId) {
        return notifications.list(tenant, userId, 0, 50).items();
    }

    private UUID site(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO work_sites (id, tenant_id, code, name, location) "
                        + "VALUES (?, ?, ?, ?, ST_SetSRID(ST_MakePoint(-99.1332, 19.4326), 4326)::geography)",
                id, tenant, "C-" + id.toString().substring(0, 8), name);
        return id;
    }

    private UUID user(String first, String last, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) "
                + "VALUES (?, ?, ?, 'x', ?, ?)", id, tenant, id + "@example.com", first, last);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) "
                + "SELECT ?, id FROM roles WHERE tenant_id IS NULL AND code = ?", id, role);
        return id;
    }
}
