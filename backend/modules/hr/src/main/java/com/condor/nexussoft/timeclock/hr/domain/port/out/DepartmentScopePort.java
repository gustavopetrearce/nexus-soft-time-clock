package com.condor.nexussoft.timeclock.hr.domain.port.out;

import java.util.UUID;

/**
 * Alcance por departamento de quien aprueba vacaciones y permisos (V46). Quien tiene
 * {@code department:manage} (admin de empresa, RR. HH.) no tiene recorte. Cualquier otro aprobador
 * solo cubre al personal de los departamentos que supervisa (V53); si la empresa no usa
 * departamentos, a todos.
 */
public interface DepartmentScopePort {

    /** {@code null} si el actor no tiene recorte; si no, su id, para recortar listados. */
    UUID listScope(UUID tenantId, UUID actorId);

    /** Verdadero si el actor puede aprobar o gestionar las solicitudes del colaborador. */
    boolean covers(UUID tenantId, UUID actorId, UUID employeeId);

    /** Sin recorte: para pruebas de reglas que no dependen del departamento. */
    static DepartmentScopePort unrestricted() {
        return new DepartmentScopePort() {
            @Override public UUID listScope(UUID tenantId, UUID actorId) { return null; }
            @Override public boolean covers(UUID tenantId, UUID actorId, UUID employeeId) { return true; }
        };
    }
}
