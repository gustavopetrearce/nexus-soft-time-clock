package com.condor.nexussoft.timeclock.reporting;

import com.condor.nexussoft.timeclock.reporting.application.AttendanceSummaryRow;
import com.condor.nexussoft.timeclock.reporting.application.AttendanceSummaryService;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeApprovalRow;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeApprovalService;
import com.condor.nexussoft.timeclock.reporting.application.OvertimePolicy;
import com.condor.nexussoft.timeclock.reporting.application.OvertimePolicyService;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Bandeja de aprobación del tiempo extra (V44), contra el SQL real. Turno de 09:00 a 18:00 (540 min
 * netos); la colaboradora sale a las 19:00, así que la jornada tiene 60 min de extra.
 */
class OvertimeApprovalIT extends PostgisIntegrationTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 8, 24);

    @Autowired
    private OvertimeApprovalService bandeja;
    @Autowired
    private OvertimePolicyService politicas;
    @Autowired
    private AttendanceSummaryService resumen;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID tenantId;
    private UUID ada;
    private UUID supervisor;
    private UUID centro;
    private UUID otroCentro;
    private UUID turno;
    private UUID entrada;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
        ada = UUID.randomUUID();
        supervisor = UUID.randomUUID();
        centro = UUID.randomUUID();
        otroCentro = UUID.randomUUID();
        turno = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        String suffix = tenantId.toString().substring(0, 8);

        jdbc.update("INSERT INTO companies (id, code, name) VALUES (?, ?, 'Empresa')", tenantId, "OA-" + suffix);
        usuario(ada, "Ada", "Lovelace", "ada-" + suffix);
        usuario(supervisor, "Grace", "Hopper", "grace-" + suffix);
        for (UUID id : List.of(centro, otroCentro)) {
            jdbc.update("INSERT INTO work_sites (id, tenant_id, code, name, location) "
                            + "VALUES (?, ?, ?, ?, ST_SetSRID(ST_MakePoint(-99.1332, 19.4326), 4326)::geography)",
                    id, tenantId, "C-" + id.toString().substring(0, 8), id.equals(centro) ? "Planta" : "Bodega");
        }
        jdbc.update("INSERT INTO schedules (id, tenant_id, code, name, timezone) VALUES (?, ?, ?, 'Oficina', 'UTC')",
                scheduleId, tenantId, "H-" + suffix);
        jdbc.update("INSERT INTO shifts (id, tenant_id, schedule_id, name, start_time, end_time, break_minutes) "
                        + "VALUES (?, ?, ?, 'Matutino', ?, ?, 0)",
                turno, tenantId, scheduleId, LocalTime.of(9, 0), LocalTime.of(18, 0));

        politicas.saveCompany(tenantId, new OvertimePolicy(false, 30, false, 30, false, false, 30, "ALL",
                List.of(), true));
        entrada = marca("ENTRADA", 9, 0);
        marca("SALIDA", 19, 0);
    }

    @Test
    void sinDecision_elExtraQuedaPendienteYNoSePaga() {
        assertThat(pendientes()).singleElement().satisfies(r -> {
            assertThat(r.entryRecordId()).isEqualTo(entrada);
            assertThat(r.payableMinutes()).isEqualTo(60);
            assertThat(r.status()).isEqualTo("PENDING");
            assertThat(r.workCenter()).isEqualTo("Planta");
        });
        assertResumen(0.0, 1.0);
    }

    @Test
    void aprobado_cuentaComoExtraYSaleDeLosPendientes() {
        bandeja.decide(tenantId, supervisor, List.of(entrada), "APPROVED", null, "Cierre de mes");

        assertThat(pendientes()).isEmpty();
        assertThat(bandeja.list(tenantId, supervisor, LUNES, LUNES, "APPROVED")).singleElement().satisfies(r -> {
            assertThat(r.approvedMinutes()).isEqualTo(60);
            assertThat(r.decidedBy()).isEqualTo("Grace Hopper");
            assertThat(r.note()).isEqualTo("Cierre de mes");
        });
        assertResumen(1.0, 0.0);
    }

    @Test
    void aprobacionParcial_soloCuentaLoAprobado() {
        bandeja.decide(tenantId, supervisor, List.of(entrada), "APPROVED", 30, null);
        assertResumen(0.5, 0.0);
    }

    @Test
    void rechazado_noSePaga() {
        bandeja.decide(tenantId, supervisor, List.of(entrada), "REJECTED", null, null);
        assertResumen(0.0, 0.0);

        // La decisión se puede cambiar.
        bandeja.decide(tenantId, supervisor, List.of(entrada), "APPROVED", null, null);
        assertResumen(1.0, 0.0);
    }

    @Test
    void nadiePuedeDecidirSobreSuPropioExtra() {
        assertThatThrownBy(() -> bandeja.decide(tenantId, ada, List.of(entrada), "APPROVED", null, null))
                .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "OVERTIME_SELF_APPROVAL");
    }

    @Test
    void noSeApruebaMasDeLoCalculado() {
        assertThatThrownBy(() -> bandeja.decide(tenantId, supervisor, List.of(entrada), "APPROVED", 90, null))
                .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "INVALID_OVERTIME_MINUTES");
    }

    @Test
    void supervisorConAmbitoDeOtroCentro_noLoVeNiLoDecide() {
        jdbc.update("INSERT INTO user_work_site_scope (user_id, work_site_id, tenant_id) VALUES (?, ?, ?)",
                supervisor, otroCentro, tenantId);
        assertThat(pendientes()).isEmpty();
        assertThatThrownBy(() -> bandeja.decide(tenantId, supervisor, List.of(entrada), "APPROVED", null, null))
                .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "OVERTIME_NOT_FOUND");
    }

    @Test
    void sinLaRegla_noHayNadaQueAprobarYElExtraSePaga() {
        politicas.saveCompany(tenantId, new OvertimePolicy(false, 30, false, 30, false, false, 30, "ALL",
                List.of(), false));
        assertThat(pendientes()).isEmpty();
        assertResumen(1.0, 0.0);
    }

    // --- utilidades ------------------------------------------------------------------------

    private List<OvertimeApprovalRow> pendientes() {
        return bandeja.list(tenantId, supervisor, LUNES, LUNES, "PENDING");
    }

    private void assertResumen(double extra, double porAprobar) {
        AttendanceSummaryRow fila = resumen.summary(tenantId, LUNES, LUNES).stream()
                .filter(r -> r.employeeName().equals("Ada Lovelace")).findFirst().orElseThrow();
        assertThat(fila.overtimeHours()).as("extra pagable").isEqualTo(extra);
        assertThat(fila.pendingOvertimeHours()).as("extra por aprobar").isEqualTo(porAprobar);
        assertThat(fila.outsideScheduleHours()).as("fuera de horario").isEqualTo(1.0);
    }

    private void usuario(UUID id, String nombre, String apellido, String email) {
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) "
                + "VALUES (?, ?, ?, 'x', ?, ?)", id, tenantId, email + "@example.com", nombre, apellido);
    }

    private UUID marca(String eventType, int hora, int minuto) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO attendance_records (id, tenant_id, server_time, user_id, work_site_id, "
                        + "shift_id, event_type, status, location, gps_accuracy_m, operation_uuid, source) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'ACCEPTED', "
                        + "ST_SetSRID(ST_MakePoint(-99.1332, 19.4326), 4326)::geography, 10, ?, 'ONLINE')",
                id, tenantId, Timestamp.from(LUNES.atTime(hora, minuto).toInstant(ZoneOffset.UTC)),
                ada, centro, turno, eventType, UUID.randomUUID());
        return id;
    }
}
