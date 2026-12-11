package com.condor.nexussoft.timeclock.attendance.domain.port.out;

import com.condor.nexussoft.timeclock.attendance.domain.BeaconSighting;

import java.util.List;
import java.util.UUID;

/** ¿El centro exige beacon y el celular vio uno de los suyos? (V42, delegado al BC Geofencing). */
public interface BeaconCheckPort {

    enum Result { NOT_REQUIRED, DETECTED, NOT_DETECTED }

    Result check(UUID tenantId, UUID workSiteId, List<BeaconSighting> sightings);

    /** Beacons del centro y si los exige, para que la app sepa qué buscar antes de enviar. */
    record SiteBeacons(boolean required, List<BeaconSighting> beacons) {
        public static SiteBeacons none() {
            return new SiteBeacons(false, List.of());
        }
    }

    SiteBeacons siteBeacons(UUID tenantId, UUID workSiteId);
}
