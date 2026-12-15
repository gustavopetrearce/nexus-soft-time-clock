package com.condor.nexussoft.timeclock.attendance.infrastructure.persistence;

import com.condor.nexussoft.timeclock.attendance.domain.port.out.LatePermitPort;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Permisos de entrada tarde (módulo hr) leídos con SQL directo, sin dependencia entre módulos. El día
 * se toma en la zona del centro, o de la empresa si el centro no la define (herencia de V4).
 */
@Repository
public class LatePermitAdapter implements LatePermitPort {

    private final JdbcTemplate jdbc;

    public LatePermitAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean hasApprovedLateArrival(UUID tenantId, UUID userId, UUID workSiteId, Instant at) {
        LocalDate day = LocalDate.ofInstant(at, zone(tenantId, workSiteId));
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM permits
                WHERE tenant_id = ? AND user_id = ? AND type = 'LATE_ARRIVAL' AND status = 'APPROVED'
                  AND start_date <= ? AND end_date >= ?""", Integer.class, tenantId, userId, day, day);
        return n != null && n > 0;
    }

    private ZoneId zone(UUID tenantId, UUID workSiteId) {
        String tz = jdbc.query("""
                SELECT COALESCE(NULLIF(ws.timezone, ''), NULLIF(c.timezone, ''))
                FROM companies c LEFT JOIN work_sites ws ON ws.id = ? AND ws.tenant_id = c.id
                WHERE c.id = ?""", rs -> rs.next() ? rs.getString(1) : null, workSiteId, tenantId);
        try {
            return tz == null || tz.isBlank() ? ZoneOffset.UTC : ZoneId.of(tz);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC; // zona mal escrita: dato corrupto, no un fallo de la marcación
        }
    }
}
