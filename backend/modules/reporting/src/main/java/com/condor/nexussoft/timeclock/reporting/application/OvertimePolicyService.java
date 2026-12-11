package com.condor.nexussoft.timeclock.reporting.application;

import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administra las reglas de tiempo extra de la empresa y de cada centro (V43). El cálculo que las
 * aplica vive en {@link JourneySegmentsSql}; aquí solo se guardan y se validan.
 */
@Service
public class OvertimePolicyService {

    static final int MAX_ELIGIBLE = 500;

    private static final String SELECT = """
            SELECT id, exit_tolerance_enabled, exit_tolerance_min, rounding_enabled, rounding_block_min,
                   ignore_early_arrival, daily_minimum_enabled, daily_minimum_min, eligibility,
                   requires_approval
            FROM overtime_policies
            """;

    /** Etiqueta legible de cada elegible, por tipo; solo se resuelven los del tenant. */
    private static final Map<String, String> LABELS = Map.of(
            "USER", "SELECT id, trim(concat(first_name, ' ', last_name, "
                    + "CASE WHEN employee_code IS NOT NULL THEN ' (' || employee_code || ')' END)) "
                    + "FROM users WHERE tenant_id = ? AND id = ANY(?)",
            "WORK_SITE", "SELECT id, name FROM work_sites WHERE tenant_id = ? AND id = ANY(?)",
            "SHIFT", "SELECT sh.id, sc.name || ' · ' || sh.name FROM shifts sh "
                    + "JOIN schedules sc ON sc.id = sh.schedule_id WHERE sh.tenant_id = ? AND sh.id = ANY(?)",
            "PROJECT", "SELECT id, code || ' · ' || name FROM projects WHERE tenant_id = ? AND id = ANY(?)");

    private final JdbcTemplate jdbc;

    public OvertimePolicyService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public OvertimePolicy company(UUID tenantId) {
        return load(tenantId, null);
    }

    @Transactional
    public OvertimePolicy saveCompany(UUID tenantId, OvertimePolicy policy) {
        save(tenantId, null, policy);
        return company(tenantId);
    }

    @Transactional(readOnly = true)
    public OvertimePolicy.ForSite site(UUID tenantId, UUID workSiteId) {
        requireSite(tenantId, workSiteId);
        OvertimePolicy own = find(tenantId, workSiteId);
        return own != null ? new OvertimePolicy.ForSite(false, own)
                           : new OvertimePolicy.ForSite(true, company(tenantId));
    }

    @Transactional
    public OvertimePolicy.ForSite saveSite(UUID tenantId, UUID workSiteId, OvertimePolicy policy) {
        requireSite(tenantId, workSiteId);
        save(tenantId, workSiteId, policy);
        return site(tenantId, workSiteId);
    }

    /** El centro vuelve a heredar la política de la empresa. */
    @Transactional
    public OvertimePolicy.ForSite inherit(UUID tenantId, UUID workSiteId) {
        requireSite(tenantId, workSiteId);
        jdbc.update("DELETE FROM overtime_policies WHERE tenant_id = ? AND work_site_id = ?", tenantId, workSiteId);
        return site(tenantId, workSiteId);
    }

    /** Búsqueda para armar la lista de elegibles: hasta 20 coincidencias del tipo pedido. */
    @Transactional(readOnly = true)
    public List<OvertimePolicy.Eligible> candidates(UUID tenantId, String kind, String query) {
        String sql = SEARCH.get(kind);
        if (sql == null) {
            throw new DomainException("OVERTIME_ELIGIBLE_INVALID", "Elemento de la lista no válido");
        }
        String like = "%" + (query == null ? "" : query.trim().toLowerCase()
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")) + "%";
        return jdbc.query(sql, (rs, i) -> new OvertimePolicy.Eligible(kind, rs.getObject(1, UUID.class),
                rs.getString(2)), tenantId, like);
    }

    private static final Map<String, String> SEARCH = Map.of(
            "USER", "SELECT id, trim(concat(first_name, ' ', last_name, "
                    + "CASE WHEN employee_code IS NOT NULL THEN ' (' || employee_code || ')' END)) AS label "
                    + "FROM users WHERE tenant_id = ? AND is_platform_admin = false AND status = 'ACTIVE' "
                    + "AND lower(concat(first_name, ' ', last_name, ' ', employee_code, ' ', email)) LIKE ? "
                    + "ORDER BY first_name, last_name LIMIT 20",
            "WORK_SITE", "SELECT id, name FROM work_sites WHERE tenant_id = ? "
                    + "AND lower(concat(code, ' ', name)) LIKE ? ORDER BY name LIMIT 20",
            "SHIFT", "SELECT sh.id, sc.name || ' · ' || sh.name FROM shifts sh "
                    + "JOIN schedules sc ON sc.id = sh.schedule_id WHERE sh.tenant_id = ? "
                    + "AND lower(concat(sc.name, ' ', sh.name)) LIKE ? ORDER BY sc.name, sh.name LIMIT 20",
            "PROJECT", "SELECT id, code || ' · ' || name FROM projects WHERE tenant_id = ? "
                    + "AND lower(concat(code, ' ', name)) LIKE ? ORDER BY code LIMIT 20");

    // --- internos ---------------------------------------------------------------------------

    private OvertimePolicy load(UUID tenantId, UUID workSiteId) {
        OvertimePolicy p = find(tenantId, workSiteId);
        return p != null ? p : OvertimePolicy.DEFAULT;
    }

    private OvertimePolicy find(UUID tenantId, UUID workSiteId) {
        String where = workSiteId == null
                ? "WHERE tenant_id = ? AND work_site_id IS NULL"
                : "WHERE tenant_id = ? AND work_site_id = ?";
        Object[] args = workSiteId == null ? new Object[] {tenantId} : new Object[] {tenantId, workSiteId};
        List<Object[]> rows = jdbc.query(SELECT + where, (rs, i) -> new Object[] {
                rs.getObject("id", UUID.class),
                new OvertimePolicy(
                        rs.getBoolean("exit_tolerance_enabled"), rs.getInt("exit_tolerance_min"),
                        rs.getBoolean("rounding_enabled"), rs.getInt("rounding_block_min"),
                        rs.getBoolean("ignore_early_arrival"),
                        rs.getBoolean("daily_minimum_enabled"), rs.getInt("daily_minimum_min"),
                        rs.getString("eligibility"), List.of(), rs.getBoolean("requires_approval"))}, args);
        if (rows.isEmpty()) {
            return null;
        }
        UUID policyId = (UUID) rows.get(0)[0];
        OvertimePolicy p = (OvertimePolicy) rows.get(0)[1];
        return new OvertimePolicy(p.exitToleranceEnabled(), p.exitToleranceMin(), p.roundingEnabled(),
                p.roundingBlockMin(), p.ignoreEarlyArrival(), p.dailyMinimumEnabled(), p.dailyMinimumMin(),
                p.eligibility(), eligible(tenantId, policyId), p.requiresApproval());
    }

    private List<OvertimePolicy.Eligible> eligible(UUID tenantId, UUID policyId) {
        List<Object[]> refs = jdbc.query(
                "SELECT kind, ref_id FROM overtime_eligible WHERE policy_id = ? ORDER BY kind, created_at",
                (rs, i) -> new Object[] {rs.getString(1), rs.getObject(2, UUID.class)}, policyId);
        Map<String, Map<UUID, String>> labels = new HashMap<>();
        for (String kind : OvertimePolicy.KINDS) {
            UUID[] ids = refs.stream().filter(r -> kind.equals(r[0])).map(r -> (UUID) r[1]).toArray(UUID[]::new);
            labels.put(kind, ids.length == 0 ? Map.of() : labels(tenantId, kind, ids));
        }
        List<OvertimePolicy.Eligible> out = new ArrayList<>();
        for (Object[] r : refs) {
            String kind = (String) r[0];
            String label = labels.get(kind).get((UUID) r[1]);
            if (label != null) {   // borrado desde entonces: ya no se muestra ni cuenta
                out.add(new OvertimePolicy.Eligible(kind, (UUID) r[1], label));
            }
        }
        return out;
    }

    private Map<UUID, String> labels(UUID tenantId, String kind, UUID[] ids) {
        Map<UUID, String> out = new HashMap<>();
        jdbc.query(con -> {
            var ps = con.prepareStatement(LABELS.get(kind));
            ps.setObject(1, tenantId);
            ps.setArray(2, con.createArrayOf("uuid", ids));
            return ps;
        }, rs -> {
            out.put(rs.getObject(1, UUID.class), rs.getString(2));
        });
        return out;
    }

    private void save(UUID tenantId, UUID workSiteId, OvertimePolicy p) {
        validate(tenantId, p);
        String conflict = workSiteId == null
                ? "(tenant_id) WHERE work_site_id IS NULL"
                : "(work_site_id) WHERE work_site_id IS NOT NULL";
        UUID policyId = jdbc.queryForObject("""
                INSERT INTO overtime_policies (tenant_id, work_site_id, exit_tolerance_enabled, exit_tolerance_min,
                       rounding_enabled, rounding_block_min, ignore_early_arrival, daily_minimum_enabled,
                       daily_minimum_min, eligibility, requires_approval)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT %s DO UPDATE SET
                       exit_tolerance_enabled = EXCLUDED.exit_tolerance_enabled,
                       exit_tolerance_min = EXCLUDED.exit_tolerance_min,
                       rounding_enabled = EXCLUDED.rounding_enabled,
                       rounding_block_min = EXCLUDED.rounding_block_min,
                       ignore_early_arrival = EXCLUDED.ignore_early_arrival,
                       daily_minimum_enabled = EXCLUDED.daily_minimum_enabled,
                       daily_minimum_min = EXCLUDED.daily_minimum_min,
                       eligibility = EXCLUDED.eligibility,
                       requires_approval = EXCLUDED.requires_approval,
                       updated_at = now()
                RETURNING id
                """.formatted(conflict), UUID.class,
                tenantId, workSiteId, p.exitToleranceEnabled(), p.exitToleranceMin(), p.roundingEnabled(),
                p.roundingBlockMin(), p.ignoreEarlyArrival(), p.dailyMinimumEnabled(), p.dailyMinimumMin(),
                p.eligibility(), p.requiresApproval());

        jdbc.update("DELETE FROM overtime_eligible WHERE policy_id = ?", policyId);
        Set<String> seen = new LinkedHashSet<>();
        for (OvertimePolicy.Eligible e : p.eligible()) {
            if (!seen.add(e.kind() + ":" + e.refId())) {
                continue;   // repetido en la petición: una sola fila
            }
            jdbc.update("INSERT INTO overtime_eligible (tenant_id, policy_id, kind, ref_id) VALUES (?, ?, ?, ?)",
                    tenantId, policyId, e.kind(), e.refId());
        }
    }

    /** Rangos de las reglas y existencia de cada elegible en el tenant. */
    void validate(UUID tenantId, OvertimePolicy p) {
        if (p.exitToleranceMin() < 1 || p.exitToleranceMin() > 240
                || p.dailyMinimumMin() < 1 || p.dailyMinimumMin() > 480
                || !OvertimePolicy.BLOCKS.contains(p.roundingBlockMin())
                || p.eligibility() == null || !OvertimePolicy.ELIGIBILITIES.contains(p.eligibility())) {
            throw new DomainException("INVALID_OVERTIME_POLICY", "Revisa los valores de las reglas de tiempo extra");
        }
        if (p.eligible().size() > MAX_ELIGIBLE) {
            throw new DomainException("OVERTIME_ELIGIBLE_LIMIT", "Máximo " + MAX_ELIGIBLE + " elementos en la lista");
        }
        if ("LISTED".equals(p.eligibility()) && p.eligible().isEmpty()) {
            throw new DomainException("OVERTIME_ELIGIBLE_EMPTY",
                    "Agrega al menos una persona, centro, turno o proyecto, o elige «Nadie»");
        }
        Map<String, Set<UUID>> byKind = new HashMap<>();
        for (OvertimePolicy.Eligible e : p.eligible()) {
            if (e.kind() == null || e.refId() == null || !OvertimePolicy.KINDS.contains(e.kind())) {
                throw new DomainException("OVERTIME_ELIGIBLE_INVALID", "Elemento de la lista no válido");
            }
            byKind.computeIfAbsent(e.kind(), k -> new LinkedHashSet<>()).add(e.refId());
        }
        for (var entry : byKind.entrySet()) {
            UUID[] ids = entry.getValue().toArray(UUID[]::new);
            if (labels(tenantId, entry.getKey(), ids).size() != ids.length) {
                throw new DomainException("OVERTIME_ELIGIBLE_INVALID", "Elemento de la lista no válido");
            }
        }
    }

    private void requireSite(UUID tenantId, UUID workSiteId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM work_sites WHERE id = ? AND tenant_id = ?",
                Integer.class, workSiteId, tenantId);
        if (n == null || n == 0) {
            throw new ResourceNotFoundException("WorkSite", workSiteId);
        }
    }
}
