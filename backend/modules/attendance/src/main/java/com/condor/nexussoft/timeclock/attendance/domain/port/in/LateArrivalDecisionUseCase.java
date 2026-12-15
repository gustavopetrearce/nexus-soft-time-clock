package com.condor.nexussoft.timeclock.attendance.domain.port.in;

import java.util.UUID;

/**
 * Decisión del supervisor sobre una ENTRADA con retardo pendiente (V47). Aprobada pasa a ACCEPTED y
 * cuenta como asistencia; rechazada queda REJECTED con LATE_NOT_APPROVED.
 */
public interface LateArrivalDecisionUseCase {

    /** Falso si la marca no existe o ya no está pendiente. */
    boolean decide(UUID tenantId, UUID attendanceId, boolean approve);

    /** Si la ENTRADA sigue esperando la decisión. */
    boolean isPending(UUID tenantId, UUID attendanceId);
}
