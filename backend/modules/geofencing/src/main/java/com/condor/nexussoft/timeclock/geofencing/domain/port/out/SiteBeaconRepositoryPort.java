package com.condor.nexussoft.timeclock.geofencing.domain.port.out;

import com.condor.nexussoft.timeclock.geofencing.domain.SiteBeacon;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de beacons por centro y de su exigencia (V42). */
public interface SiteBeaconRepositoryPort {

    boolean isRequired(UUID tenantId, UUID workSiteId);

    void setRequired(UUID tenantId, UUID workSiteId, boolean required);

    List<SiteBeacon> findBySite(UUID tenantId, UUID workSiteId);

    Optional<SiteBeacon> findById(UUID tenantId, UUID beaconId);

    boolean exists(UUID workSiteId, String namespaceId, String instanceId);

    SiteBeacon save(SiteBeacon beacon);

    void delete(UUID tenantId, UUID beaconId);
}
