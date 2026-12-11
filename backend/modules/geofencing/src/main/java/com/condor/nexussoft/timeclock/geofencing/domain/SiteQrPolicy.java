package com.condor.nexussoft.timeclock.geofencing.domain;

import java.util.UUID;

/**
 * Política de QR de un centro (V41). {@code rotationSeconds} nulo = QR fijo, el comportamiento
 * histórico y el valor por defecto: ningún centro queda obligado a usar la pantalla rotativa.
 * {@code displayKey} es el secreto de la URL de la pantalla que muestra el QR vigente.
 */
public record SiteQrPolicy(UUID workSiteId, UUID tenantId, Integer rotationSeconds, String displayKey) {

    public static final int MIN_ROTATION_SECONDS = 10;
    public static final int MAX_ROTATION_SECONDS = 300;

    public static SiteQrPolicy staticFor(UUID tenantId, UUID workSiteId) {
        return new SiteQrPolicy(workSiteId, tenantId, null, null);
    }

    public boolean isRotating() {
        return rotationSeconds != null;
    }
}
