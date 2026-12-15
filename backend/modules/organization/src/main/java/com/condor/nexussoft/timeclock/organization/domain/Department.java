package com.condor.nexussoft.timeclock.organization.domain;

import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import java.util.UUID;

/** Departamento o área de la empresa: un supervisor y su personal (V46). */
public record Department(UUID id, UUID tenantId, String name, UUID supervisorId) {

    public static final int NAME_MAX = 120;

    public Department {
        name = name == null ? "" : name.trim();
        if (name.isEmpty()) {
            throw new DomainException("DEPARTMENT_NAME_REQUIRED", "El nombre del departamento es obligatorio.");
        }
        if (name.length() > NAME_MAX) {
            throw new DomainException("DEPARTMENT_NAME_TOO_LONG",
                    "El nombre del departamento no puede exceder " + NAME_MAX + " caracteres.");
        }
        if (supervisorId == null) {
            throw new DomainException("DEPARTMENT_SUPERVISOR_REQUIRED", "Asigna un supervisor al departamento.");
        }
    }

    public static Department create(UUID tenantId, String name, UUID supervisorId) {
        return new Department(UUID.randomUUID(), tenantId, name, supervisorId);
    }

    public Department rename(String newName, UUID newSupervisorId) {
        return new Department(id, tenantId, newName, newSupervisorId);
    }
}
