package com.condor.nexussoft.timeclock.attendance.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Reloj checador físico (V49, Hikvision ISAPI). Manda sus eventos a una URL con clave secreta
 * propia; sus marcas van al centro {@link #workSiteId}. {@link #zone} (la del centro o la de la
 * empresa) se usa solo si el evento llega sin desfase horario.
 */
public record TimeClock(UUID id, UUID tenantId, String name, UUID workSiteId, List<String> allowedIps,
                        boolean active, Instant lastSeenAt, String lastIp, ZoneId zone) {

    public TimeClock {
        allowedIps = allowedIps == null ? List.of() : List.copyOf(allowedIps);
    }

    /** Sin IPs configuradas acepta cualquiera. */
    public boolean acceptsIp(String ip) {
        return allowedIps.isEmpty() || allowedIps.contains(ip);
    }
}
