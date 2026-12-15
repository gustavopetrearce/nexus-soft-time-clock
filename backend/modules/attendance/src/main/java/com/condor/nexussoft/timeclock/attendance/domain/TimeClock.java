package com.condor.nexussoft.timeclock.attendance.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Reloj checador físico (V49). Se identifica solo por su número de serie: el protocolo ADMS de
 * ZKTeco no lleva contraseña, así que únicamente se aceptan relojes dados de alta y, si se
 * configuran, desde sus IPs permitidas. Sus marcas van al centro {@link #workSiteId} y su hora
 * local se interpreta en {@link #zone} (la del centro o, si no tiene, la de la empresa).
 */
public record TimeClock(UUID id, UUID tenantId, String serialNumber, String name, UUID workSiteId,
                        List<String> allowedIps, boolean active, Instant lastSeenAt, String lastIp, ZoneId zone) {

    public TimeClock {
        allowedIps = allowedIps == null ? List.of() : List.copyOf(allowedIps);
    }

    /** Sin IPs configuradas acepta cualquiera. */
    public boolean acceptsIp(String ip) {
        return allowedIps.isEmpty() || allowedIps.contains(ip);
    }
}
