package com.condor.nexussoft.timeclock.incidents.infrastructure.persistence;

import com.condor.nexussoft.timeclock.incidents.domain.port.out.IncidentScopePort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Alcance por departamento (V46) con SQL nativo, sin dependencia de compilación con organization ni
 * hr. Misma condición que {@code hr...DepartmentScopeQuery}: si cambia la regla, cambian las dos.
 */
@Component
public class IncidentScopeQuery implements IncidentScopePort {

    /** {@code :scope} supervisa el departamento de {@code userColumn}, o {@code :tenant} no usa departamentos. */
    static String condition(String userColumn) {
        return " and (not exists (select 1 from departments d where d.tenant_id = :tenant)"
                + " or exists (select 1 from department_members dm join department_supervisors ds"
                + " on ds.department_id = dm.department_id"
                + " where dm.user_id = " + userColumn + " and ds.user_id = :scope))";
    }

    @PersistenceContext
    private EntityManager em;

    @Override
    public UUID listScope(UUID tenantId, UUID actorId) {
        return unrestricted(tenantId, actorId) ? null : actorId;
    }

    @Override
    public boolean covers(UUID tenantId, UUID actorId, UUID employeeId) {
        if (unrestricted(tenantId, actorId)) return true;
        Number n = (Number) em.createNativeQuery("select count(*) from users u where u.id = :user and u.tenant_id = :tenant"
                        + condition("u.id"))
                .setParameter("user", employeeId)
                .setParameter("tenant", tenantId)
                .setParameter("scope", actorId)
                .getSingleResult();
        return n.longValue() > 0;
    }

    private boolean unrestricted(UUID tenantId, UUID actorId) {
        Number n = (Number) em.createNativeQuery("""
                        select count(*) from users u
                        join user_roles ur on ur.user_id = u.id
                        join role_permissions rp on rp.role_id = ur.role_id
                        join permissions p on p.id = rp.permission_id
                        where u.id = :actor and u.tenant_id = :tenant and p.code = 'department:manage'""")
                .setParameter("actor", actorId)
                .setParameter("tenant", tenantId)
                .getSingleResult();
        return n.longValue() > 0;
    }
}
