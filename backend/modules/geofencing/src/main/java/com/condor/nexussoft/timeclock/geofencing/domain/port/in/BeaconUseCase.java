package com.condor.nexussoft.timeclock.geofencing.domain.port.in;

import com.condor.nexussoft.timeclock.geofencing.domain.BeaconSettings;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteBeacon;

import java.util.List;
import java.util.UUID;

/** Beacons Bluetooth por centro (V42): alta, baja, exigencia y verificación al registrar. */
public interface BeaconUseCase {

    /** Beacon que el celular dice haber visto, en el formato que sea (se normaliza al comparar). */
    record DetectedBeacon(String namespaceId, String instanceId, Integer rssi) {
    }

    enum Verdict {
        /** El centro no exige beacon. */
        NOT_REQUIRED,
        /** El centro lo exige y el celular vio al menos uno de sus beacons. */
        DETECTED,
        /** El centro lo exige y el celular no vio ninguno de sus beacons. */
        NOT_DETECTED
    }

    BeaconSettings settings(UUID tenantId, UUID workSiteId);

    /** Exigir beacon requiere tener al menos uno dado de alta. */
    BeaconSettings setRequired(UUID tenantId, UUID workSiteId, boolean required);

    SiteBeacon addBeacon(UUID tenantId, UUID workSiteId, String namespaceId, String instanceId, String label);

    /** No se puede quitar el último beacon de un centro que los exige. */
    void removeBeacon(UUID tenantId, UUID workSiteId, UUID beaconId);

    /**
     * Veredicto para un registro. No lanza excepciones: participa de la transacción del registro de
     * asistencia, que no debe quedar marcada para rollback. Sin centro siempre es NOT_REQUIRED.
     */
    Verdict check(UUID tenantId, UUID workSiteId, List<DetectedBeacon> detected);
}
