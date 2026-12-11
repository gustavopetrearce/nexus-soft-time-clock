package com.condor.nexussoft.timeclock.geofencing.domain.port.out;

import java.util.Optional;
import java.util.UUID;

/** ¿El centro de trabajo pertenece al tenant? Evita geocercas o QR sobre centros de otra empresa. */
public interface WorkSiteDirectoryPort {

    boolean belongsToTenant(UUID tenantId, UUID workSiteId);

    /** Nombre del centro, para rotular la pantalla del QR. */
    Optional<String> name(UUID tenantId, UUID workSiteId);
}
