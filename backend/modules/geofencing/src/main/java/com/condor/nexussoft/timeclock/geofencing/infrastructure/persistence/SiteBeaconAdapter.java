package com.condor.nexussoft.timeclock.geofencing.infrastructure.persistence;

import com.condor.nexussoft.timeclock.geofencing.domain.SiteBeacon;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteBeaconRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Acceso directo a {@code site_beacons} y {@code site_beacon_policies} (V42). */
@Repository
public class SiteBeaconAdapter implements SiteBeaconRepositoryPort {

    private static final String COLUMNS = "id, tenant_id, work_site_id, namespace_id, instance_id, label";

    private static final RowMapper<SiteBeacon> MAPPER = (rs, i) -> new SiteBeacon(
            rs.getObject("id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("work_site_id", UUID.class),
            rs.getString("namespace_id").trim(),
            rs.getString("instance_id").trim(),
            rs.getString("label"));

    private final JdbcTemplate jdbc;

    public SiteBeaconAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isRequired(UUID tenantId, UUID workSiteId) {
        if (tenantId == null || workSiteId == null) {
            return false;
        }
        return jdbc.queryForList("SELECT required FROM site_beacon_policies WHERE tenant_id = ? AND work_site_id = ?",
                Boolean.class, tenantId, workSiteId).stream().findFirst().orElse(false);
    }

    @Override
    public void setRequired(UUID tenantId, UUID workSiteId, boolean required) {
        jdbc.update("""
                INSERT INTO site_beacon_policies (work_site_id, tenant_id, required, updated_at)
                VALUES (?, ?, ?, now())
                ON CONFLICT (work_site_id) DO UPDATE SET required = EXCLUDED.required, updated_at = now()
                """, workSiteId, tenantId, required);
    }

    @Override
    public List<SiteBeacon> findBySite(UUID tenantId, UUID workSiteId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM site_beacons WHERE tenant_id = ? AND work_site_id = ? "
                + "ORDER BY created_at, id", MAPPER, tenantId, workSiteId);
    }

    @Override
    public Optional<SiteBeacon> findById(UUID tenantId, UUID beaconId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM site_beacons WHERE tenant_id = ? AND id = ?",
                MAPPER, tenantId, beaconId).stream().findFirst();
    }

    @Override
    public boolean exists(UUID workSiteId, String namespaceId, String instanceId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM site_beacons "
                + "WHERE work_site_id = ? AND namespace_id = ? AND instance_id = ?",
                Integer.class, workSiteId, namespaceId, instanceId);
        return n != null && n > 0;
    }

    @Override
    public SiteBeacon save(SiteBeacon b) {
        jdbc.update("INSERT INTO site_beacons (id, tenant_id, work_site_id, namespace_id, instance_id, label) "
                + "VALUES (?, ?, ?, ?, ?, ?)", b.id(), b.tenantId(), b.workSiteId(), b.namespaceId(),
                b.instanceId(), b.label());
        return b;
    }

    @Override
    public void delete(UUID tenantId, UUID beaconId) {
        jdbc.update("DELETE FROM site_beacons WHERE tenant_id = ? AND id = ?", tenantId, beaconId);
    }
}
