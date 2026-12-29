package com.condor.nexussoft.timeclock.scheduling.domain.port.in;

import com.condor.nexussoft.timeclock.scheduling.domain.Schedule;
import com.condor.nexussoft.timeclock.scheduling.domain.Shift;
import com.condor.nexussoft.timeclock.scheduling.domain.ShiftAssignment;
import com.condor.nexussoft.timeclock.shared.domain.Paged;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Administración de horarios, turnos y asignaciones (RF-08), acotada al tenant. */
public interface SchedulingUseCase {

    Schedule createSchedule(UUID tenantId, SchedulingCommands.CreateScheduleCommand command);

    Schedule updateSchedule(UUID tenantId, UUID scheduleId, SchedulingCommands.UpdateScheduleCommand command);

    Schedule getSchedule(UUID tenantId, UUID scheduleId);

    /**
     * Variante no excepcional de {@link #getSchedule}. Ver {@link #findShift} para el porqué.
     */
    Optional<Schedule> findSchedule(UUID tenantId, UUID scheduleId);

    Paged<Schedule> listSchedules(UUID tenantId, int page, int size, String search);

    default Shift createShift(UUID tenantId, UUID scheduleId, SchedulingCommands.ShiftData data) {
        return createShift(tenantId, scheduleId, data, null);
    }

    /** @param breakRules reglas de descanso (V38); {@code null} = admite todas. */
    Shift createShift(UUID tenantId, UUID scheduleId, SchedulingCommands.ShiftData data,
                      SchedulingCommands.BreakRules breakRules);

    default Shift updateShift(UUID tenantId, UUID shiftId, SchedulingCommands.ShiftData data) {
        return updateShift(tenantId, shiftId, data, null);
    }

    /** @param breakRules reglas de descanso (V38); {@code null} = se conservan las actuales. */
    Shift updateShift(UUID tenantId, UUID shiftId, SchedulingCommands.ShiftData data,
                      SchedulingCommands.BreakRules breakRules);

    Shift getShift(UUID tenantId, UUID shiftId);

    /**
     * Variante no excepcional de {@link #getShift}: para quien solo evalúa la ventana horaria, un turno
     * ausente es una condición normal. Lanzar desde un método {@code @Transactional} marca rollback-only
     * la transacción del llamador aunque este capture la excepción, y su commit falla después con
     * {@code UnexpectedRollbackException}.
     */
    Optional<Shift> findShift(UUID tenantId, UUID shiftId);

    List<Shift> listShifts(UUID tenantId, UUID scheduleId);

    ShiftAssignment assignShift(UUID tenantId, SchedulingCommands.AssignShiftCommand command);


    /** Todo o nada: si un colaborador no existe, no se asigna a ninguno. */

    List<ShiftAssignment> assignShiftToMany(UUID tenantId, SchedulingCommands.AssignShiftToManyCommand c);

    /** El colaborador no cambia. Valida empalmes contra sus demás asignaciones. */
    ShiftAssignment updateAssignment(UUID tenantId, UUID assignmentId, SchedulingCommands.UpdateAssignmentCommand command);

    /** Borra la asignación también para los días pasados; para conservar el historial se edita su fin. */
    void deleteAssignment(UUID tenantId, UUID assignmentId);

    List<ShiftAssignment> listAssignments(UUID tenantId, UUID userId);
}
