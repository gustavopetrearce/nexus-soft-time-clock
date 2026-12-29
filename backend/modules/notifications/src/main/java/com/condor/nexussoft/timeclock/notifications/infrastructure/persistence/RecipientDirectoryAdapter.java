package com.condor.nexussoft.timeclock.notifications.infrastructure.persistence;

import com.condor.nexussoft.timeclock.notifications.domain.port.out.RecipientDirectoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Destinatarios por permiso (roles del usuario) y ámbito de centros (RN-33). */
@Component
public class RecipientDirectoryAdapter implements RecipientDirectoryPort {

    /** Tope de destinatarios de un aviso: una empresa no tiene cientos de aprobadores. */
    static final int MAX_RECIPIENTS = 200;

    private final JdbcTemplate jdbc;

    public RecipientDirectoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<UUID> holdersOf(UUID tenantId, String permission, UUID workSiteId, UUID excludeUserId) {
        return jdbc.queryForList("""
                SELECT DISTINCT u.id
                FROM users u
                JOIN user_roles ur ON ur.user_id = u.id
                JOIN role_permissions rp ON rp.role_id = ur.role_id
                JOIN permissions p ON p.id = rp.permission_id AND p.code = ?
                WHERE u.tenant_id = ? AND u.status = 'ACTIVE'
                  AND u.id IS DISTINCT FROM CAST(? AS uuid)
                  AND (CAST(? AS uuid) IS NULL
                       OR NOT EXISTS (SELECT 1 FROM user_work_site_scope s WHERE s.user_id = u.id)
                       OR EXISTS (SELECT 1 FROM user_work_site_scope s
                                  WHERE s.user_id = u.id AND s.work_site_id = CAST(? AS uuid)))
                  -- Departamentos (V53): si la empresa los usa, solo los supervisores del departamento del
                  -- colaborador (o quien administra departamentos) lo atienden.
                  AND (CAST(? AS uuid) IS NULL
                       OR NOT EXISTS (SELECT 1 FROM departments d WHERE d.tenant_id = u.tenant_id)
                       OR EXISTS (SELECT 1 FROM department_members dm JOIN department_supervisors ds ON ds.department_id = dm.department_id
                                  WHERE dm.user_id = CAST(? AS uuid) AND ds.user_id = u.id)
                       OR EXISTS (SELECT 1 FROM user_roles ur2
                                  JOIN role_permissions rp2 ON rp2.role_id = ur2.role_id
                                  JOIN permissions p2 ON p2.id = rp2.permission_id AND p2.code = 'department:manage'
                                  WHERE ur2.user_id = u.id))
                LIMIT ?
                """, UUID.class, permission, tenantId, excludeUserId, workSiteId, workSiteId,
                excludeUserId, excludeUserId, MAX_RECIPIENTS);
    }

    @Override
    public Optional<String> displayName(UUID tenantId, UUID userId) {
        List<String> names = jdbc.queryForList("SELECT nullif(trim(concat(first_name, ' ', last_name)), '') "
                + "FROM users WHERE tenant_id = ? AND id = ?", String.class, tenantId, userId);
        return names.stream().filter(n -> n != null && !n.isBlank()).findFirst();
    }

    @Override
    public Optional<UUID> workSiteOfRecord(UUID tenantId, UUID attendanceId) {
        List<UUID> ids = jdbc.queryForList("SELECT work_site_id FROM attendance_records WHERE tenant_id = ? AND id = ? "
                + "LIMIT 1", UUID.class, tenantId, attendanceId);
        return ids.stream().filter(java.util.Objects::nonNull).findFirst();
    }
}
