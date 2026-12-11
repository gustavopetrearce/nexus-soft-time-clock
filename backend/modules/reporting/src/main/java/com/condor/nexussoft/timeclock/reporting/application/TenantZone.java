package com.condor.nexussoft.timeclock.reporting.application;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Zona horaria de la empresa, para cortar por día local los listados de marcas. Sin ella un día se
 * cortaba a medianoche UTC —las 18:00 en México— y las marcas de la tarde aparecían en el día
 * siguiente. Una zona vacía o mal escrita cae a UTC, el comportamiento anterior.
 */
@Component
public class TenantZone {

    private final JdbcTemplate jdbc;

    public TenantZone(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ZoneId of(UUID tenantId) {
        String tz = jdbc.query("SELECT timezone FROM companies WHERE id = ?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId);
        if (tz == null || tz.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(tz.trim());
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }
}
