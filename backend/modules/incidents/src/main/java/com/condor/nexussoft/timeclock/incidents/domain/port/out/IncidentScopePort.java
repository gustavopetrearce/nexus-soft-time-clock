package com.condor.nexussoft.timeclock.incidents.domain.port.out;

import java.util.UUID;

/**
 * Alcance por departamento de quien atiende incidencias (V46): con {@code department:manage} ve todas;
 * cualquier otro, las del personal de los departamentos que supervisa y las de quien no tiene
 * departamento. Mismo criterio que vacaciones y permisos (hr).
 */
public interface IncidentScopePort {

    /** {@code null} si el actor no tiene recorte; si no, su id, para recortar listados. */
    UUID listScope(UUID tenantId, UUID actorId);

    boolean covers(UUID tenantId, UUID actorId, UUID employeeId);
}
