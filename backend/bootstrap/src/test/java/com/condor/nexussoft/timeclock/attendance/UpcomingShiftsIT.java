package com.condor.nexussoft.timeclock.attendance;

import com.condor.nexussoft.timeclock.support.PostgisIntegrationTest;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.SchedulePolicyPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.SchedulePolicyPort.ShiftSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Turnos próximos para los avisos del teléfono: zona, días de la semana y horario inactivo. */
class UpcomingShiftsIT extends PostgisIntegrationTest {

    private static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");
    /** Lunes 14/12/2026, 07:00 en México. */
    private static final Instant NOW = ZonedDateTime.of(2026, 12, 14, 7, 0, 0, 0, MEXICO).toInstant();

    @Autowired
    private SchedulePolicyPort schedule;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID tenantId;
    private UUID userId;
    private UUID horario;

    @BeforeEach
    void seed() {
        tenantId = UUID.randomUUID();
        userId = UUID.randomUUID();
        String s = tenantId.toString().substring(0, 8);
        jdbc.update("INSERT INTO companies (id, code, name, timezone) VALUES (?, ?, ?, ?)",
                tenantId, "UP-" + s, "Empresa", MEXICO.getId());
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, employee_code) "
                + "VALUES (?, ?, ?, 'x', 'Ada', 'Lovelace', ?)", userId, tenantId, "ada-" + s + "@example.com", "E-" + s);
        horario = UUID.randomUUID();
        jdbc.update("INSERT INTO schedules (id, tenant_id, code, name) VALUES (?, ?, ?, 'Horario')",
                horario, tenantId, "H-" + s);
    }

    @Test
    void devuelveLosTurnosDeHoyYManana_enHoraLocalYSoloSusDias() {
        // Matutino todos los días; vespertino solo los martes.
        asignar(turno("Matutino", LocalTime.of(9, 0), LocalTime.of(18, 0)), null);
        asignar(turno("Vespertino", LocalTime.of(14, 0), LocalTime.of(22, 0)), 1 << (DayOfWeek.TUESDAY.getValue() - 1));

        List<ShiftSlot> slots = schedule.upcoming(tenantId, userId, NOW, NOW.plus(Duration.ofHours(24)));

        assertThat(slots).extracting(ShiftSlot::name).containsExactly("Matutino");
        assertThat(slots.get(0).start()).isEqualTo(ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, MEXICO).toInstant());
        assertThat(slots.get(0).end()).isEqualTo(ZonedDateTime.of(2026, 12, 14, 18, 0, 0, 0, MEXICO).toInstant());

        // Con 36 h de horizonte entra el martes: matutino y vespertino, en orden.
        assertThat(schedule.upcoming(tenantId, userId, NOW, NOW.plus(Duration.ofHours(36))))
                .extracting(ShiftSlot::name).containsExactly("Matutino", "Matutino", "Vespertino");
    }

    @Test
    void unTurnoTerminado_oDeUnHorarioInactivo_noSeAvisa() {
        asignar(turno("Nocturno corto", LocalTime.of(1, 0), LocalTime.of(6, 0)), null);
        assertThat(schedule.upcoming(tenantId, userId, NOW, NOW.plus(Duration.ofHours(12)))).isEmpty();

        asignar(turno("Matutino", LocalTime.of(9, 0), LocalTime.of(18, 0)), null);
        jdbc.update("UPDATE schedules SET status = 'INACTIVE' WHERE id = ?", horario);
        assertThat(schedule.upcoming(tenantId, userId, NOW, NOW.plus(Duration.ofHours(12)))).isEmpty();
    }

    private UUID turno(String nombre, LocalTime inicio, LocalTime fin) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shifts (id, tenant_id, schedule_id, name, start_time, end_time) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId, horario, nombre, inicio, fin);
        return id;
    }

    private void asignar(UUID shiftId, Integer weekdays) {
        jdbc.update("INSERT INTO shift_assignments (tenant_id, user_id, shift_id, valid_from, weekdays) VALUES (?, ?, ?, ?, ?)",
                tenantId, userId, shiftId, LocalDate.of(2026, 12, 1), weekdays);
    }
}
