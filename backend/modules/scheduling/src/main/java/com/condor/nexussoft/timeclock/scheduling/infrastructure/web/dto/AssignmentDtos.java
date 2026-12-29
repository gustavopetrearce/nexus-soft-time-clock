package com.condor.nexussoft.timeclock.scheduling.infrastructure.web.dto;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotEmpty;
import java.util.Set;
import java.util.List;
import java.time.DayOfWeek;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import com.condor.nexussoft.timeclock.scheduling.domain.ShiftAssignment;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

/** DTOs de asignación de turnos. */
public final class AssignmentDtos {

    private AssignmentDtos() {
    }

    public record AssignmentRequest(
            @NotNull UUID userId,
            @NotNull UUID shiftId,
            UUID workSiteId,
            @NotNull LocalDate validFrom,
            LocalDate validTo,
            /** V48: días en que rige; vacío o nulo = todos. */
            Set<DayOfWeek> weekdays,
            /** V48: rige una semana de cada N (1 = todas). */
            @Min(1) @Max(ShiftAssignment.MAX_EVERY_WEEKS) Integer everyWeeks) {
    }

    /** Edición: el colaborador no cambia. */
    public record AssignmentUpdateRequest(
            @NotNull UUID shiftId,
            UUID workSiteId,
            @NotNull LocalDate validFrom,
            LocalDate validTo,
            Set<DayOfWeek> weekdays,
            @Min(1) @Max(ShiftAssignment.MAX_EVERY_WEEKS) Integer everyWeeks) {
    }

    /** Varios colaboradores a la vez (máx. 500, el tope de los selectores). */
    public record BulkAssignmentRequest(
            @NotEmpty @Size(max = 500) List<@NotNull UUID> userIds,
            @NotNull UUID shiftId,
            UUID workSiteId,
            @NotNull LocalDate validFrom,
            LocalDate validTo,
            Set<DayOfWeek> weekdays,
            @Min(1) @Max(ShiftAssignment.MAX_EVERY_WEEKS) Integer everyWeeks) {
    }

    public record AssignmentResponse(UUID id, UUID userId, UUID shiftId, UUID workSiteId,
                                     LocalDate validFrom, LocalDate validTo,
                                     List<DayOfWeek> weekdays, int everyWeeks) {
        public static AssignmentResponse from(ShiftAssignment a) {
            return new AssignmentResponse(a.id(), a.userId(), a.shiftId(), a.workSiteId(),
                    a.validFrom(), a.validTo(), a.weekdays().stream().sorted().toList(), a.everyWeeks());
        }
    }
}
