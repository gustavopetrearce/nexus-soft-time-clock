package com.condor.nexussoft.timeclock.attendance.infrastructure.integration;

import com.condor.nexussoft.timeclock.attendance.domain.BeaconSighting;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.BeaconCheckPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.BeaconUseCase;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Puente hacia el BC Geofencing para verificar los beacons del centro (V42). */
@Component
public class BeaconCheckAdapter implements BeaconCheckPort {

    private final BeaconUseCase beacons;

    public BeaconCheckAdapter(BeaconUseCase beacons) {
        this.beacons = beacons;
    }

    @Override
    public Result check(UUID tenantId, UUID workSiteId, List<BeaconSighting> sightings) {
        List<BeaconUseCase.DetectedBeacon> detected = sightings == null ? List.of() : sightings.stream()
                .map(s -> new BeaconUseCase.DetectedBeacon(s.namespaceId(), s.instanceId(), s.rssi()))
                .toList();
        return switch (beacons.check(tenantId, workSiteId, detected)) {
            case NOT_REQUIRED -> Result.NOT_REQUIRED;
            case DETECTED -> Result.DETECTED;
            case NOT_DETECTED -> Result.NOT_DETECTED;
        };
    }

    @Override
    public SiteBeacons siteBeacons(UUID tenantId, UUID workSiteId) {
        try {
            var settings = beacons.settings(tenantId, workSiteId);
            return new SiteBeacons(settings.required(), settings.beacons().stream()
                    .map(b -> new BeaconSighting(b.namespaceId(), b.instanceId(), null))
                    .toList());
        } catch (com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException e) {
            return SiteBeacons.none();
        }
    }
}
