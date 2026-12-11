package com.condor.nexussoft.timeclock.geofencing.domain;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Beacon Bluetooth Eddystone-UID instalado en un centro (V42): namespace de 10 bytes e instancia de
 * 6 bytes, guardados en hexadecimal minúscula para que la comparación con lo que detecta el celular
 * no dependa de mayúsculas ni separadores.
 */
public record SiteBeacon(UUID id, UUID tenantId, UUID workSiteId, String namespaceId, String instanceId,
                         String label) {

    private static final Pattern NAMESPACE = Pattern.compile("^[0-9a-f]{20}$");
    private static final Pattern INSTANCE = Pattern.compile("^[0-9a-f]{12}$");

    /** Quita espacios, guiones, dos puntos y un prefijo 0x, y pasa a minúscula. */
    public static String normalize(String hex) {
        if (hex == null) {
            return "";
        }
        String s = hex.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("0x")) {
            s = s.substring(2);
        }
        return s.replaceAll("[\\s:-]", "");
    }

    public static boolean validNamespace(String normalized) {
        return NAMESPACE.matcher(normalized).matches();
    }

    public static boolean validInstance(String normalized) {
        return INSTANCE.matcher(normalized).matches();
    }

    /** ¿Coincide con un beacon detectado (namespace e instancia en cualquier formato)? */
    public boolean matches(String namespace, String instance) {
        return namespaceId.equals(normalize(namespace)) && instanceId.equals(normalize(instance));
    }
}
