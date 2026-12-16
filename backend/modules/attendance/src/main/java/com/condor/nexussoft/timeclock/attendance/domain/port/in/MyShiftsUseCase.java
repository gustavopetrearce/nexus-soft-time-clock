package com.condor.nexussoft.timeclock.attendance.domain.port.in;

import com.condor.nexussoft.timeclock.attendance.domain.port.out.SchedulePolicyPort.ShiftSlot;

import java.util.List;
import java.util.UUID;

/** Turnos del colaborador en las próximas 24 h, para los avisos y la actividad en vivo del teléfono. */
public interface MyShiftsUseCase {

    List<ShiftSlot> upcoming(UUID tenantId, UUID userId);
}
