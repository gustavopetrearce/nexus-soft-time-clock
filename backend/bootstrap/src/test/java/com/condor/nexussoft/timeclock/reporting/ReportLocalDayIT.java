package com.condor.nexussoft.timeclock.reporting;

import com.condor.nexussoft.timeclock.reporting.application.AttendanceSummaryRow;
import com.condor.nexussoft.timeclock.reporting.application.AttendanceSummaryService;
import com.condor.nexussoft.timeclock.reporting.application.SiteHoursRow;
import com.condor.nexussoft.timeclock.reporting.application.SiteHoursService;
import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Corte del rango de los reportes de horas en el día <b>local</b>, contra el SQL real.
 *
 * <p>Antes el rango se cortaba a medianoche UTC —las 18:00 en México—, así que quien salía después
 * de esa hora el último día del corte se quedaba con 0 horas ese día, y un turno nocturno que
 * empezaba ese día perdía su salida. Ahora cada jornada se fecha con el día local de su ENTRADA y se
 * cuenta completa.</p>
 */
class ReportLocalDayIT extends PostgisIntegrationTest {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final LocalDate LUNES = LocalDate.of(2026, 8, 24);

    @Autowired
    private SiteHoursService siteHours;
    @Autowired
    private AttendanceSummaryService resumen;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID tenantId;
    private UUID userId;
    private UUID centro;
    private UUID scheduleId;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
        userId = UUID.randomUUID();
        centro = UUID.randomUUID();
        scheduleId = UUID.randomUUID();
        String suffix = tenantId.toString().substring(0, 8);

        jdbc.update("INSERT INTO companies (id, code, name, timezone) VALUES (?, ?, ?, 'America/Mexico_City')",
                tenantId, "LD-" + suffix, "Empresa en México");
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) "
                        + "VALUES (?, ?, ?, 'x', 'Ada', 'Lovelace')",
                userId, tenantId, "ada-" + suffix + "@example.com");
        jdbc.update("INSERT INTO work_sites (id, tenant_id, code, name, location) "
                        + "VALUES (?, ?, ?, 'Planta', ST_SetSRID(ST_MakePoint(-99.1332, 19.4326), 4326)::geography)",
                centro, tenantId, "P-" + suffix);
        // Sin zona propia: hereda la de la empresa.
        jdbc.update("INSERT INTO schedules (id, tenant_id, code, name) VALUES (?, ?, ?, 'Horario')",
                scheduleId, tenantId, "H-" + suffix);
    }

    /** Sale a las 18:30 hora de México (00:30 UTC del día siguiente) el último día del corte. */
    @Test
    void salidaDespuesDeLas18_elUltimoDiaDelCorte_cuenta() {
        marca("ENTRADA", null, LUNES.atTime(9, 0));
        marca("SALIDA", null, LUNES.atTime(18, 30));

        assertThat(siteHours.byWorkSite(tenantId, LUNES, LUNES))
                .containsExactly(new SiteHoursRow("—", "Ada Lovelace", "Planta", 9.5, 0.0, 9.5));
    }

    /**
     * Turno nocturno de 22:00 a 07:00 (9 h netas): cuenta como un día, el de la entrada, con sus 9 h
     * completas y sin extras, aunque la salida caiga al día siguiente y fuera del corte.
     */
    @Test
    void turnoNocturno_cuentaUnDiaConSusHorasCompletas() {
        UUID nocturno = turnoNocturno();
        marca("ENTRADA", nocturno, LUNES.atTime(22, 0));
        marca("SALIDA", nocturno, LUNES.plusDays(1).atTime(7, 0));

        AttendanceSummaryRow lunes = fila(LUNES, LUNES);
        assertThat(lunes.attendedDays()).isEqualTo(1);
        assertThat(lunes.workedHours()).isEqualTo(9.0);
        assertThat(lunes.overtimeHours()).isEqualTo(0.0);

        // El martes no se le atribuye nada: la jornada es del lunes.
        AttendanceSummaryRow martes = fila(LUNES.plusDays(1), LUNES.plusDays(1));
        assertThat(martes.attendedDays()).isZero();
        assertThat(martes.workedHours()).isEqualTo(0.0);
    }

    /** El turno nocturno del domingo no entra a un reporte que empieza el lunes, ni le roba horas. */
    @Test
    void turnoNocturnoDelDiaAnterior_quedaFueraDelRango() {
        UUID nocturno = turnoNocturno();
        marca("ENTRADA", nocturno, LUNES.minusDays(1).atTime(22, 0));
        marca("SALIDA", nocturno, LUNES.atTime(7, 0));
        marca("ENTRADA", nocturno, LUNES.atTime(22, 0));
        marca("SALIDA", nocturno, LUNES.plusDays(1).atTime(7, 0));

        AttendanceSummaryRow semana = fila(LUNES, LUNES.plusDays(4));
        assertThat(semana.attendedDays()).isEqualTo(1);
        assertThat(semana.workedHours()).isEqualTo(9.0);
    }

    /** Una zona mal escrita en el centro no rompe el reporte: se usa la de la empresa. */
    @Test
    void zonaInvalidaEnElCentro_usaLaDeLaEmpresa() {
        jdbc.update("UPDATE work_sites SET timezone = 'Marte/Base' WHERE id = ?", centro);
        marca("ENTRADA", null, LUNES.atTime(19, 0));     // 01:00 UTC del martes
        marca("SALIDA", null, LUNES.atTime(23, 0));

        assertThat(fila(LUNES, LUNES).workedHours()).isEqualTo(4.0);
    }

    // --- utilidades ------------------------------------------------------------------------

    private AttendanceSummaryRow fila(LocalDate desde, LocalDate hasta) {
        return resumen.summary(tenantId, desde, hasta).get(0);
    }

    private UUID turnoNocturno() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shifts (id, tenant_id, schedule_id, name, start_time, end_time, "
                        + "crosses_midnight, break_minutes) VALUES (?, ?, ?, 'Nocturno', ?, ?, true, 0)",
                id, tenantId, scheduleId, LocalTime.of(22, 0), LocalTime.of(7, 0));
        return id;
    }

    /** Marca a la hora local de México indicada. */
    private void marca(String eventType, UUID shiftId, LocalDateTime local) {
        jdbc.update("INSERT INTO attendance_records (id, tenant_id, server_time, user_id, work_site_id, "
                        + "shift_id, event_type, status, location, gps_accuracy_m, operation_uuid, source) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'ACCEPTED', "
                        + "ST_SetSRID(ST_MakePoint(-99.1332, 19.4326), 4326)::geography, 10, ?, 'ONLINE')",
                UUID.randomUUID(), tenantId, Timestamp.from(local.atZone(MX).toInstant()),
                userId, centro, shiftId, eventType, UUID.randomUUID());
    }
}
