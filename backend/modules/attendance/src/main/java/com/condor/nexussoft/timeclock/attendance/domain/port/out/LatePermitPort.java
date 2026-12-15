package com.condor.nexussoft.timeclock.attendance.domain.port.out;

import java.time.Instant;
import java.util.UUID;

/** Si el colaborador tiene un permiso de entrada tarde aprobado para el día de la marca (V32). */
public interface LatePermitPort {

    boolean hasApprovedLateArrival(UUID tenantId, UUID userId, UUID workSiteId, Instant at);
}
