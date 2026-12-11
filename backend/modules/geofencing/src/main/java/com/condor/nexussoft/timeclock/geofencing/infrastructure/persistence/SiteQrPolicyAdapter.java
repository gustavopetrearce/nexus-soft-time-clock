package com.condor.nexussoft.timeclock.geofencing.infrastructure.persistence;

import com.condor.nexussoft.timeclock.geofencing.domain.SiteQrPolicy;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteQrPolicyRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Acceso directo a {@code site_qr_policies} (mismo precedente que {@link WorkSiteDirectoryAdapter}). */
@Repository
public class SiteQrPolicyAdapter implements SiteQrPolicyRepositoryPort {

    private static final String COLUMNS = "work_site_id, tenant_id, rotation_seconds, display_key";

    private static final RowMapper<SiteQrPolicy> MAPPER = (rs, i) -> new SiteQrPolicy(
            rs.getObject("work_site_id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            (Integer) rs.getObject("rotation_seconds"),
            rs.getString("display_key"));

    private final JdbcTemplate jdbc;

    public SiteQrPolicyAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<SiteQrPolicy> find(UUID tenantId, UUID workSiteId) {
        if (tenantId == null || workSiteId == null) {
            return Optional.empty();
        }
        return jdbc.query("SELECT " + COLUMNS + " FROM site_qr_policies WHERE tenant_id = ? AND work_site_id = ?",
                MAPPER, tenantId, workSiteId).stream().findFirst();
    }

    @Override
    public Optional<SiteQrPolicy> findByDisplayKey(String displayKey) {
        if (displayKey == null || displayKey.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("SELECT " + COLUMNS + " FROM site_qr_policies WHERE display_key = ?",
                MAPPER, displayKey).stream().findFirst();
    }

    @Override
    public SiteQrPolicy save(SiteQrPolicy p) {
        jdbc.update("""
                INSERT INTO site_qr_policies (work_site_id, tenant_id, rotation_seconds, display_key, updated_at)
                VALUES (?, ?, ?, ?, now())
                ON CONFLICT (work_site_id) DO UPDATE
                   SET rotation_seconds = EXCLUDED.rotation_seconds,
                       display_key      = EXCLUDED.display_key,
                       updated_at       = now()
                """, p.workSiteId(), p.tenantId(), p.rotationSeconds(), p.displayKey());
        return p;
    }
}
