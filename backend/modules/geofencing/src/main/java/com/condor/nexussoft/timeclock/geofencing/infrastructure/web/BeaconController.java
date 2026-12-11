package com.condor.nexussoft.timeclock.geofencing.infrastructure.web;

import com.condor.nexussoft.timeclock.geofencing.domain.BeaconSettings;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteBeacon;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.BeaconUseCase;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Beacons Bluetooth del centro (V42). Mismo permiso que la geocerca: {@code geofence:manage}. */
@RestController
@RequestMapping("/api/v1/work-sites/{workSiteId}/beacons")
@PreAuthorize("hasAuthority('geofence:manage')")
public class BeaconController {

    private final BeaconUseCase beacons;

    public BeaconController(BeaconUseCase beacons) {
        this.beacons = beacons;
    }

    public record BeaconResponse(UUID id, String namespaceId, String instanceId, String label) {
        static BeaconResponse from(SiteBeacon b) {
            return new BeaconResponse(b.id(), b.namespaceId(), b.instanceId(), b.label());
        }
    }

    public record BeaconSettingsResponse(UUID workSiteId, boolean required, List<BeaconResponse> beacons) {
        static BeaconSettingsResponse from(BeaconSettings s) {
            return new BeaconSettingsResponse(s.workSiteId(), s.required(),
                    s.beacons().stream().map(BeaconResponse::from).toList());
        }
    }

    public record BeaconRequest(@NotBlank @Size(max = 40) String namespaceId,
                                @NotBlank @Size(max = 30) String instanceId,
                                @Size(max = 100) String label) {
    }

    public record BeaconRequiredRequest(@NotNull Boolean required) {
    }

    @GetMapping
    public BeaconSettingsResponse settings(@PathVariable UUID workSiteId) {
        return BeaconSettingsResponse.from(beacons.settings(tenant(), workSiteId));
    }

    @PutMapping("/required")
    public BeaconSettingsResponse setRequired(@PathVariable UUID workSiteId,
                                              @Valid @RequestBody BeaconRequiredRequest r) {
        return BeaconSettingsResponse.from(beacons.setRequired(tenant(), workSiteId, r.required()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BeaconResponse add(@PathVariable UUID workSiteId, @Valid @RequestBody BeaconRequest r) {
        return BeaconResponse.from(beacons.addBeacon(tenant(), workSiteId, r.namespaceId(), r.instanceId(), r.label()));
    }

    @DeleteMapping("/{beaconId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID workSiteId, @PathVariable UUID beaconId) {
        beacons.removeBeacon(tenant(), workSiteId, beaconId);
    }

    private UUID tenant() {
        return TenantContext.require();
    }
}
