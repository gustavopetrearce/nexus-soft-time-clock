package com.condor.nexussoft.timeclock.scheduling.domain.port.in;

import java.util.List;
import java.time.DayOfWeek;
import com.condor.nexussoft.timeclock.scheduling.domain.Shift;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

public final class SchedulingCommands {

    private SchedulingCommands() {
    }

    public record CreateScheduleCommand(String code, String name, String timezone) {
    }

    public record UpdateScheduleCommand(String name, String timezone, String status) {
    }

    /**
     * Reglas de descanso de un turno (V38): {@code restricted} limita las categorías a
     * {@code breakTypeIds}; sin ninguna, el turno no admite descansos.
     */
    public record BreakRules(boolean restricted, Set<UUID> breakTypeIds) {
    }

    /** {@code workdayType}: jornada legal (V48); {@code null} = sin tope legal. */
    public record ShiftData(String name, LocalTime startTime, LocalTime endTime, boolean crossesMidnight,
                            int breakMinutes, int lateToleranceMin, int earlyToleranceMin,
                            int windowBeforeMin, int windowAfterMin, Shift.WorkdayType workdayType) {

        public ShiftData(String name, LocalTime startTime, LocalTime endTime, boolean crossesMidnight,
                         int breakMinutes, int lateToleranceMin, int earlyToleranceMin,
                         int windowBeforeMin, int windowAfterMin) {
            this(name, startTime, endTime, crossesMidnight, breakMinutes, lateToleranceMin, earlyToleranceMin,
                    windowBeforeMin, windowAfterMin, null);
        }
    }

    /**
     * {@code weekdays}: días en que rige (V48); vacío o {@code null} = todos. {@code everyWeeks}: rige
     * una semana de cada N desde la de {@code validFrom}.
     */
    /** El mismo turno, con los mismos días y vigencia, para varios colaboradores a la vez. */
    public record AssignShiftToManyCommand(List<UUID> userIds, UUID shiftId, UUID workSiteId,
                                           LocalDate validFrom, LocalDate validTo,
                                           Set<DayOfWeek> weekdays, int everyWeeks) {
        public AssignShiftCommand forUser(UUID userId) {
            return new AssignShiftCommand(userId, shiftId, workSiteId, validFrom, validTo, weekdays, everyWeeks);
        }
    }

    /** Sustituye los datos de una asignación existente; el colaborador se conserva. */
    public record UpdateAssignmentCommand(UUID shiftId, UUID workSiteId, LocalDate validFrom, LocalDate validTo,
                                          Set<DayOfWeek> weekdays, int everyWeeks) {
    }

    public record AssignShiftCommand(UUID userId, UUID shiftId, UUID workSiteId,
                                     LocalDate validFrom, LocalDate validTo,
                                     Set<DayOfWeek> weekdays, int everyWeeks) {

        /** Todos los días, todas las semanas. */
        public AssignShiftCommand(UUID userId, UUID shiftId, UUID workSiteId, LocalDate validFrom, LocalDate validTo) {
            this(userId, shiftId, workSiteId, validFrom, validTo, null, 1);
        }
    }
}
