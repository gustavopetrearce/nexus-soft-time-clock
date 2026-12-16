package com.condor.nexussoft.timeclock.attendance.infrastructure.integration;

import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * ¿Genera tiempo extra este colaborador? Lee la política de extras (V43) con SQL directo, sin
 * depender del módulo reporting: la del centro si tiene, si no la de la empresa; sin política, todos.
 * Mismo criterio de elegibilidad que el cálculo de reportes ({@code JourneySegmentsSql}); el proyecto
 * es el de su contrato por proyecto vigente.
 */
@Component
public class OvertimeEligibilityQuery {

    private static final String SQL = """
            select case coalesce(pol.eligibility, 'ALL')
                       when 'ALL' then true
                       when 'NONE' then false
                       else exists (
                           select 1 from overtime_eligible oe
                           where oe.policy_id = pol.id
                             and ((oe.kind = 'USER' and oe.ref_id = :user)
                               or (oe.kind = 'WORK_SITE' and oe.ref_id = cast(:site as uuid))
                               or (oe.kind = 'SHIFT' and oe.ref_id = :shift)
                               or (oe.kind = 'PROJECT' and oe.ref_id in (
                                       select ec.project_id from employment_contracts ec
                                       where ec.tenant_id = :tenant and ec.user_id = :user
                                         and ec.status = 'ACTIVE' and ec.project_id is not null))))
                   end
            from (select 1) one
            left join lateral (
                select op.id, op.eligibility from overtime_policies op
                where op.tenant_id = :tenant
                  and (op.work_site_id = cast(:site as uuid) or op.work_site_id is null)
                order by (op.work_site_id is null)
                limit 1) pol on true""";

    private final NamedParameterJdbcTemplate jdbc;

    public OvertimeEligibilityQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isEligible(UUID tenantId, UUID userId, UUID workSiteId, UUID shiftId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenant", tenantId).addValue("user", userId)
                .addValue("site", workSiteId).addValue("shift", shiftId);
        return Boolean.TRUE.equals(jdbc.queryForObject(SQL, p, Boolean.class));
    }
}
