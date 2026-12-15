package com.condor.nexussoft.timeclock.scheduling.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Asignación de un turno a un colaborador con vigencia (RF-08). Desde V48 puede regir solo ciertos
 * días de la semana ({@link #weekdays}, vacío = todos) y una semana de cada {@link #everyWeeks},
 * contando desde la semana de {@link #validFrom}: así se arman turnos mixtos (matutino lunes a
 * miércoles, vespertino jueves y viernes) y rotativos (una semana de día, otra de noche).
 */
public class ShiftAssignment {

    public static final int MAX_EVERY_WEEKS = 8;

    private final UUID id;
    private final UUID tenantId;
    private final UUID userId;
    private final UUID shiftId;
    private final UUID workSiteId;
    private final LocalDate validFrom;
    private final LocalDate validTo;
    private final Set<DayOfWeek> weekdays;
    private final int everyWeeks;

    public ShiftAssignment(UUID id, UUID tenantId, UUID userId, UUID shiftId, UUID workSiteId,
                           LocalDate validFrom, LocalDate validTo) {
        this(id, tenantId, userId, shiftId, workSiteId, validFrom, validTo, null, 1);
    }

    public ShiftAssignment(UUID id, UUID tenantId, UUID userId, UUID shiftId, UUID workSiteId,
                           LocalDate validFrom, LocalDate validTo, Set<DayOfWeek> weekdays, int everyWeeks) {
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new IllegalArgumentException("validTo no puede ser anterior a validFrom");
        }
        if (everyWeeks < 1 || everyWeeks > MAX_EVERY_WEEKS) {
            throw new IllegalArgumentException("La rotación debe ser de 1 a " + MAX_EVERY_WEEKS + " semanas");
        }
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.shiftId = shiftId;
        this.workSiteId = workSiteId;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.weekdays = weekdays == null || weekdays.isEmpty() ? Set.of() : Set.copyOf(weekdays);
        this.everyWeeks = everyWeeks;
    }

    public static ShiftAssignment create(UUID tenantId, UUID userId, UUID shiftId, UUID workSiteId,
                                         LocalDate validFrom, LocalDate validTo) {
        return create(tenantId, userId, shiftId, workSiteId, validFrom, validTo, null, 1);
    }

    public static ShiftAssignment create(UUID tenantId, UUID userId, UUID shiftId, UUID workSiteId,
                                         LocalDate validFrom, LocalDate validTo,
                                         Set<DayOfWeek> weekdays, int everyWeeks) {
        return new ShiftAssignment(UUID.randomUUID(), tenantId, userId, shiftId, workSiteId, validFrom, validTo,
                weekdays, everyWeeks);
    }

    /** ¿Rige en la jornada de ese día? (vigencia, día de la semana y semana de la rotación). */
    public boolean appliesOn(LocalDate date) {
        if (date.isBefore(validFrom) || (validTo != null && date.isAfter(validTo))) {
            return false;
        }
        if (!weekdays.isEmpty() && !weekdays.contains(date.getDayOfWeek())) {
            return false;
        }
        long weeks = ChronoUnit.WEEKS.between(monday(validFrom), monday(date));
        return weeks % everyWeeks == 0;
    }

    /**
     * Días de la semana en que las dos asignaciones pueden regir a la vez: vigencias que se tocan,
     * días en común y semanas de rotación que coinciden. Vacío = nunca coinciden.
     * ponytail: no revisa si la semana común cae dentro del tramo compartido de vigencias; con
     * vigencias de semanas o más, coincide.
     */
    public Set<DayOfWeek> sharedDays(ShiftAssignment o) {
        if ((validTo != null && validTo.isBefore(o.validFrom)) || (o.validTo != null && o.validTo.isBefore(validFrom))) {
            return Set.of();
        }
        // Semanas activas: w ≡ inicio (mod cada); dos rotaciones coinciden si la diferencia de
        // inicios es múltiplo del MCD de sus periodos.
        long offset = ChronoUnit.WEEKS.between(monday(validFrom), monday(o.validFrom));
        if (offset % gcd(everyWeeks, o.everyWeeks) != 0) {
            return Set.of();
        }
        Set<DayOfWeek> days = EnumSet.allOf(DayOfWeek.class);
        if (!weekdays.isEmpty()) days.retainAll(weekdays);
        if (!o.weekdays.isEmpty()) days.retainAll(o.weekdays);
        return days;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    private static LocalDate monday(LocalDate d) {
        return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Máscara ISO para persistir: bit 0 = lunes … bit 6 = domingo; {@code null} = todos los días. */
    public Integer weekdaysMask() {
        if (weekdays.isEmpty()) return null;
        int mask = 0;
        for (DayOfWeek d : weekdays) mask |= 1 << (d.getValue() - 1);
        return mask;
    }

    public static Set<DayOfWeek> weekdaysFromMask(Integer mask) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        if (mask == null) return days;
        for (DayOfWeek d : DayOfWeek.values()) {
            if ((mask & (1 << (d.getValue() - 1))) != 0) days.add(d);
        }
        return days;
    }

    public UUID id() { return id; }
    public UUID tenantId() { return tenantId; }
    public UUID userId() { return userId; }
    public UUID shiftId() { return shiftId; }
    public UUID workSiteId() { return workSiteId; }
    public LocalDate validFrom() { return validFrom; }
    public LocalDate validTo() { return validTo; }
    /** Vacío = todos los días. */
    public Set<DayOfWeek> weekdays() { return weekdays; }
    public int everyWeeks() { return everyWeeks; }
}
