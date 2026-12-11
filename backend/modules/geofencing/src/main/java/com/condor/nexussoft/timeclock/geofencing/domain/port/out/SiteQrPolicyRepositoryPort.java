package com.condor.nexussoft.timeclock.geofencing.domain.port.out;

import com.condor.nexussoft.timeclock.geofencing.domain.SiteQrPolicy;

import java.util.Optional;
import java.util.UUID;

/** Persistencia de la política de QR por centro (V41). */
public interface SiteQrPolicyRepositoryPort {

    Optional<SiteQrPolicy> find(UUID tenantId, UUID workSiteId);

    /** Búsqueda por el secreto de la pantalla; no conoce el tenant porque la pantalla no inicia sesión. */
    Optional<SiteQrPolicy> findByDisplayKey(String displayKey);

    /** Alta o actualización de la fila del centro. */
    SiteQrPolicy save(SiteQrPolicy policy);
}
