package com.condor.nexussoft.timeclock.reporting;

import com.condor.nexussoft.timeclock.reporting.application.AttendanceSummaryRow;
import com.condor.nexussoft.timeclock.reporting.application.AttendanceSummaryService;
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
 * Reglas de tiempo extra por empresa y por centro (V43), contra el SQL real. Turno de 09:00 a 18:00
 * sin descanso: 540 min netos. El tiempo fuera de horario es siempre el real; el extra, el que queda
 * tras las reglas y la elegibilidad.
 */
class OvertimeRulesIT extends PostgisIntegrationTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 8, 24);

    @Autowired
    private AttendanceSummaryService resumen;
    @Autowired
    private OvertimePolicyService politicas;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID tenantId;
    private UUID userId;
    private UUID centro;
    private UUID otroCentro;
    private UUID turno;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
        userId = UUID.randomUUID();
        centro = UUID.randomUUID();
        otroCentro = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        turno = UUID.randomUUID();
        String suffix = tenantId.toString().substring(0, 8);

        jdbc.update("INSERT INTO companies (id, code, name) VALUES (?, ?, 'Empresa')", tenantId, "OT-" + suffix);
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, employee_code) "
                        + "VALUES (?, ?, ?, 'x', 'Ada', 'Lovelace', 'E-1')",
                userId, tenantId, "ada-" + suffix + "@example.com");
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
    }

    @Test
    void sinReglas_todoLoDeMasEsExtra() {
        jornada(9, 0, 19, 30);
        assertHoras(1.5, 1.5);
    }

    @Test
    void toleranciaDeSalida_descuentaLosPrimerosMinutos() {
        empresa(reglas(true, 30, false, 30, false, false, 30, "ALL", List.of()));
        jornada(9, 0, 19, 30);       // 90 min fuera de horario − 30 de tolerancia
        assertHoras(1.0, 1.5);
    }

    @Test
    void toleranciaDeSalida_unPicoNoCuenta() {
        empresa(reglas(true, 30, false, 30, false, false, 30, "ALL", List.of()));
        jornada(9, 0, 18, 30);       // salió 30 min tarde: pico
        assertHoras(0.0, 0.5);
    }

    @Test
    void redondeo_cuentaBloquesCompletosHaciaAbajo() {
        empresa(reglas(false, 30, true, 60, false, false, 30, "ALL", List.of()));
        jornada(9, 0, 19, 30);       // 90 min → un bloque de 60
        assertHoras(1.0, 1.5);
    }

    @Test
    void llegadaAnticipada_noGeneraExtra() {
        empresa(reglas(false, 30, false, 30, true, false, 30, "ALL", List.of()));
        jornada(8, 0, 18, 0);        // llegó una hora antes y salió puntual
        assertHoras(0.0, 1.0);
    }

    @Test
    void minimoDiario_porDebajoNoCuenta() {
        empresa(reglas(false, 30, false, 30, false, true, 60, "ALL", List.of()));
        jornada(9, 0, 18, 30);
        assertHoras(0.0, 0.5);
    }

    @Test
    void nadie_generaExtra_peroSeVeElTiempoFueraDeHorario() {
        empresa(reglas(false, 30, false, 30, false, false, 30, "NONE", List.of()));
        jornada(9, 0, 19, 0);
        assertHoras(0.0, 1.0);
    }

    @Test
    void soloAutorizados_porPersona() {
        empresa(reglas(false, 30, false, 30, false, false, 30, "LISTED",
                List.of(new OvertimePolicy.Eligible("USER", userId, null))));
        jornada(9, 0, 19, 0);
        assertHoras(1.0, 1.0);
    }

    @Test
    void soloAutorizados_quienNoEstaEnLaLista_noGeneraExtra() {
        empresa(reglas(false, 30, false, 30, false, false, 30, "LISTED",
                List.of(new OvertimePolicy.Eligible("WORK_SITE", otroCentro, null))));
        jornada(9, 0, 19, 0);        // trabajó en «Planta», la lista solo tiene «Bodega»
        assertHoras(0.0, 1.0);
    }

    @Test
    void soloAutorizados_porTurno() {
        empresa(reglas(false, 30, false, 30, false, false, 30, "LISTED",
                List.of(new OvertimePolicy.Eligible("SHIFT", turno, null))));
        jornada(9, 0, 19, 0);
        assertHoras(1.0, 1.0);
    }

    @Test
    void lasReglasDelCentro_mandanSobreLasDeLaEmpresa() {
        empresa(reglas(false, 30, false, 30, false, false, 30, "NONE", List.of()));
        politicas.saveSite(tenantId, centro, reglas(true, 30, false, 30, false, false, 30, "ALL", List.of()));
        jornada(9, 0, 19, 30);
        assertHoras(1.0, 1.5);

        // Al volver a heredar, aplica de nuevo la de la empresa: nadie genera extra.
        politicas.inherit(tenantId, centro);
        assertHoras(0.0, 1.5);
    }

    @Test
    void laPoliticaGuardada_devuelveLasEtiquetasDeLaLista() {
        OvertimePolicy guardada = politicas.saveCompany(tenantId, reglas(false, 30, false, 30, false, false, 30,
                "LISTED", List.of(new OvertimePolicy.Eligible("USER", userId, null),
                        new OvertimePolicy.Eligible("USER", userId, null),
                        new OvertimePolicy.Eligible("WORK_SITE", centro, null))));
        assertThat(guardada.eligible()).extracting(OvertimePolicy.Eligible::label)
                .containsExactlyInAnyOrder("Ada Lovelace (E-1)", "Planta");
        assertThat(politicas.site(tenantId, otroCentro).inherited()).isTrue();
    }

    @Test
    void listaVaciaOElementoDeOtraEmpresa_seRechazan() {
        assertThatThrownBy(() -> empresa(reglas(false, 30, false, 30, false, false, 30, "LISTED", List.of())))
                .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "OVERTIME_ELIGIBLE_EMPTY");
        assertThatThrownBy(() -> empresa(reglas(false, 30, false, 30, false, false, 30, "LISTED",
                List.of(new OvertimePolicy.Eligible("USER", UUID.randomUUID(), null)))))
                .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "OVERTIME_ELIGIBLE_INVALID");
    }

    // --- utilidades ------------------------------------------------------------------------

    private static OvertimePolicy reglas(boolean tol, int tolMin, boolean round, int block, boolean early,
                                         boolean min, int minMin, String eligibility,
                                         List<OvertimePolicy.Eligible> eligible) {
        return new OvertimePolicy(tol, tolMin, round, block, early, min, minMin, eligibility, eligible);
    }

    private void empresa(OvertimePolicy p) {
        politicas.saveCompany(tenantId, p);
    }

    private void assertHoras(double extra, double fueraDeHorario) {
        AttendanceSummaryRow fila = resumen.summary(tenantId, LUNES, LUNES).get(0);
        assertThat(fila.overtimeHours()).as("extra pagable").isEqualTo(extra);
        assertThat(fila.outsideScheduleHours()).as("fuera de horario").isEqualTo(fueraDeHorario);
    }

    private void jornada(int hEntrada, int mEntrada, int hSalida, int mSalida) {
        marca("ENTRADA", LUNES.atTime(hEntrada, mEntrada));
        marca("SALIDA", LUNES.atTime(hSalida, mSalida));
    }

    private void marca(String eventType, java.time.LocalDateTime utc) {
        jdbc.update("INSERT INTO attendance_records (id, tenant_id, server_time, user_id, work_site_id, "
                        + "shift_id, event_type, status, location, gps_accuracy_m, operation_uuid, source) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'ACCEPTED', "
                        + "ST_SetSRID(ST_MakePoint(-99.1332, 19.4326), 4326)::geography, 10, ?, 'ONLINE')",
                UUID.randomUUID(), tenantId, Timestamp.from(utc.toInstant(ZoneOffset.UTC)),
                userId, centro, turno, eventType, UUID.randomUUID());
    }
}
