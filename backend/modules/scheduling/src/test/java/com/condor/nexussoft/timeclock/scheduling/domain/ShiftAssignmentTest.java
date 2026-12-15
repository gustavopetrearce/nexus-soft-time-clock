package com.condor.nexussoft.timeclock.scheduling.domain;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.THURSDAY;
import static java.time.DayOfWeek.WEDNESDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ShiftAssignmentTest {

    /** Lunes 4 de enero de 2027. */
    private static final LocalDate LUNES = LocalDate.of(2027, 1, 4);

    private static ShiftAssignment asignacion(LocalDate desde, Set<DayOfWeek> dias, int cadaSemanas) {
        return ShiftAssignment.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null,
                desde, null, dias, cadaSemanas);
    }

    @Test
    void sinDias_rigeTodosLosDias_comoAntes() {
        ShiftAssignment a = asignacion(LUNES, null, 1);
        for (int i = 0; i < 7; i++) {
            assertThat(a.appliesOn(LUNES.plusDays(i))).isTrue();
        }
        assertThat(a.appliesOn(LUNES.minusDays(1))).isFalse();
        assertThat(a.weekdaysMask()).isNull();
    }

    @Test
    void matutinoLunesAMiercoles_vespertinoJuevesYViernes() {
        ShiftAssignment matutino = asignacion(LUNES, Set.of(MONDAY, DayOfWeek.TUESDAY, WEDNESDAY), 1);
        ShiftAssignment vespertino = asignacion(LUNES, Set.of(THURSDAY, FRIDAY), 1);

        assertThat(matutino.appliesOn(LUNES.plusDays(2))).isTrue();    // miércoles
        assertThat(matutino.appliesOn(LUNES.plusDays(3))).isFalse();   // jueves
        assertThat(vespertino.appliesOn(LUNES.plusDays(3))).isTrue();
        assertThat(vespertino.appliesOn(LUNES.plusDays(5))).isFalse(); // sábado: descanso
    }

    @Test
    void rotacionDeDosSemanas_alternaConLaQueEmpiezaLaSemanaSiguiente() {
        // Empieza en miércoles: la semana cuenta desde su lunes.
        ShiftAssignment dia = asignacion(LUNES.plusDays(2), null, 2);
        ShiftAssignment noche = asignacion(LUNES.plusDays(7), null, 2);

        assertThat(dia.appliesOn(LUNES.plusDays(4))).isTrue();     // semana 1
        assertThat(noche.appliesOn(LUNES.plusDays(4))).isFalse();
        assertThat(dia.appliesOn(LUNES.plusDays(8))).isFalse();    // semana 2
        assertThat(noche.appliesOn(LUNES.plusDays(8))).isTrue();
        assertThat(dia.appliesOn(LUNES.plusDays(14))).isTrue();    // semana 3
        assertThat(noche.appliesOn(LUNES.plusDays(14))).isFalse();
    }

    @Test
    void laMascaraIdaYVuelta() {
        ShiftAssignment a = asignacion(LUNES, Set.of(MONDAY, SATURDAY), 1);
        assertThat(a.weekdaysMask()).isEqualTo(1 | 1 << 5);
        assertThat(ShiftAssignment.weekdaysFromMask(a.weekdaysMask())).containsExactlyInAnyOrder(MONDAY, SATURDAY);
    }

    @Test
    void rotacionFueraDeRango_seRechaza() {
        assertThatThrownBy(() -> asignacion(LUNES, null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> asignacion(LUNES, null, 9)).isInstanceOf(IllegalArgumentException.class);
    }
}
