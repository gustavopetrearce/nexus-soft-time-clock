package com.condor.nexussoft.timeclock.scheduling.infrastructure.persistence;

import java.util.Set;
import java.util.Map;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Collection;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.TenantDirectoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Consulta directa a {@code users} y {@code work_sites} (lectura provisional entre módulos, mismo
 * precedente que los adaptadores de política de Attendance y Geofencing).
 */
@Repository
public class TenantDirectoryAdapter implements TenantDirectoryPort {

    private final JdbcTemplate jdbc;

    public TenantDirectoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isTenantUser(UUID tenantId, UUID userId) {
        return exists("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", tenantId, userId);
    }

    @Override
    public boolean isTenantWorkSite(UUID tenantId, UUID workSiteId) {
        return exists("SELECT count(*) FROM work_sites WHERE id = ? AND tenant_id = ?", tenantId, workSiteId);
    }

    @Override
    public Set<UUID> tenantUsers(UUID tenantId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) return Set.of();
        return new HashSet<>(jdbc.queryForList("SELECT id FROM users WHERE tenant_id = ? AND id = ANY(?)",
                UUID.class, tenantId, userIds.toArray(UUID[]::new)));
    }

    @Override
    public Map<UUID, String> userNames(UUID tenantId, Collection<UUID> userIds) {
        Map<UUID, String> names = new HashMap<>();
        if (userIds.isEmpty()) return names;
        jdbc.query("SELECT id, trim(concat(first_name, ' ', last_name)) FROM users WHERE tenant_id = ? AND id = ANY(?)",
                rs -> { names.put(rs.getObject(1, UUID.class), rs.getString(2)); },
                tenantId, userIds.toArray(UUID[]::new));
        return names;
    }

    private boolean exists(String sql, UUID tenantId, UUID id) {
        if (tenantId == null || id == null) {
            return false;
        }
        Integer n = jdbc.queryForObject(sql, Integer.class, id, tenantId);
        return n != null && n > 0;
    }
}
