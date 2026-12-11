package com.condor.nexussoft.timeclock.geofencing.application;

import com.condor.nexussoft.timeclock.geofencing.domain.BeaconSettings;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteBeacon;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.BeaconUseCase;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteBeaconRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.WorkSiteDirectoryPort;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class BeaconService implements BeaconUseCase {

    /** Tope de beacons por centro: suficiente para una nave grande, evita cargas absurdas. */
    static final int MAX_BEACONS_PER_SITE = 50;

    private final SiteBeaconRepositoryPort beacons;
    private final WorkSiteDirectoryPort workSites;

    public BeaconService(SiteBeaconRepositoryPort beacons, WorkSiteDirectoryPort workSites) {
        this.beacons = beacons;
        this.workSites = workSites;
    }

    @Override
    @Transactional(readOnly = true)
    public BeaconSettings settings(UUID tenantId, UUID workSiteId) {
        requireWorkSite(tenantId, workSiteId);
        return current(tenantId, workSiteId);
    }

    @Override
    @Transactional
    public BeaconSettings setRequired(UUID tenantId, UUID workSiteId, boolean required) {
        requireWorkSite(tenantId, workSiteId);
        if (required && beacons.findBySite(tenantId, workSiteId).isEmpty()) {
            throw new DomainException("BEACONS_EMPTY", "Da de alta al menos un beacon antes de exigirlo");
        }
        beacons.setRequired(tenantId, workSiteId, required);
        return current(tenantId, workSiteId);
    }

    @Override
    @Transactional
    public SiteBeacon addBeacon(UUID tenantId, UUID workSiteId, String namespaceId, String instanceId, String label) {
        requireWorkSite(tenantId, workSiteId);
        String ns = SiteBeacon.normalize(namespaceId);
        String inst = SiteBeacon.normalize(instanceId);
        if (!SiteBeacon.validNamespace(ns) || !SiteBeacon.validInstance(inst)) {
            throw new DomainException("INVALID_BEACON_ID",
                    "El namespace debe tener 20 caracteres hexadecimales y la instancia 12");
        }
        if (beacons.exists(workSiteId, ns, inst)) {
            throw new DomainException("BEACON_DUPLICATE", "Ese beacon ya está dado de alta en el centro");
        }
        if (beacons.findBySite(tenantId, workSiteId).size() >= MAX_BEACONS_PER_SITE) {
            throw new DomainException("BEACON_LIMIT", "Un centro admite hasta " + MAX_BEACONS_PER_SITE + " beacons");
        }
        String cleanLabel = label == null || label.isBlank() ? null : label.trim();
        return beacons.save(new SiteBeacon(UUID.randomUUID(), tenantId, workSiteId, ns, inst, cleanLabel));
    }

    @Override
    @Transactional
    public void removeBeacon(UUID tenantId, UUID workSiteId, UUID beaconId) {
        requireWorkSite(tenantId, workSiteId);
        SiteBeacon beacon = beacons.findById(tenantId, beaconId)
                .filter(b -> b.workSiteId().equals(workSiteId))
                .orElseThrow(() -> new ResourceNotFoundException("Beacon", beaconId));
        if (beacons.isRequired(tenantId, workSiteId) && beacons.findBySite(tenantId, workSiteId).size() == 1) {
            throw new DomainException("BEACON_LAST_REQUIRED",
                    "No se puede quitar el último beacon mientras el centro lo exija");
        }
        beacons.delete(tenantId, beacon.id());
    }

    // Sin @Transactional: se invoca dentro de la transacción del registro de asistencia.
    @Override
    public Verdict check(UUID tenantId, UUID workSiteId, List<DetectedBeacon> detected) {
        if (workSiteId == null || !beacons.isRequired(tenantId, workSiteId)) {
            return Verdict.NOT_REQUIRED;
        }
        if (detected == null || detected.isEmpty()) {
            return Verdict.NOT_DETECTED;
        }
        List<SiteBeacon> installed = beacons.findBySite(tenantId, workSiteId);
        boolean seen = detected.stream().anyMatch(d ->
                installed.stream().anyMatch(b -> b.matches(d.namespaceId(), d.instanceId())));
        return seen ? Verdict.DETECTED : Verdict.NOT_DETECTED;
    }

    private BeaconSettings current(UUID tenantId, UUID workSiteId) {
        return new BeaconSettings(workSiteId, beacons.isRequired(tenantId, workSiteId),
                beacons.findBySite(tenantId, workSiteId));
    }

    private void requireWorkSite(UUID tenantId, UUID workSiteId) {
        if (!workSites.belongsToTenant(tenantId, workSiteId)) {
            throw new ResourceNotFoundException("Centro de trabajo", workSiteId);
        }
    }
}
