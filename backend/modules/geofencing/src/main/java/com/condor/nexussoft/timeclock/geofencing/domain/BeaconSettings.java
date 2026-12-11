package com.condor.nexussoft.timeclock.geofencing.domain;

import java.util.List;
import java.util.UUID;

/** Beacons de un centro y si los exige al registrar (V42). Por defecto no se exigen. */
public record BeaconSettings(UUID workSiteId, boolean required, List<SiteBeacon> beacons) {
}
