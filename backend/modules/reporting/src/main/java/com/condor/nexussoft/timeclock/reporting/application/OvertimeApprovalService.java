package com.condor.nexussoft.timeclock.reporting.application;

import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bandeja de aprobación del tiempo extra (V44). El extra se calcula al vuelo con
 * {@link JourneySegmentsSql}, el mismo cálculo de los reportes; aquí solo se guarda la decisión del
 * supervisor, ligada a la ENTRADA que abre la jornada.
 *
 * <p>Si el supervisor tiene un ámbito de centros ({@code user_work_site_scope}, RN-33), solo ve y
 * decide las jornadas que empezaron en esos centros; sin ámbito, las de toda la empresa.</p>
 */
@Service
public class OvertimeApprovalService {

    static final int MAX_DAYS = 62;
    static final int MAX_ROWS = 1000;
    static final int MAX_BATCH = 200;
    static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED", "ALL");

    private static final String SQL = "WITH " + JourneySegmentsSql.ctes(false) + """
            ,
            scope AS (
                SELECT work_site_id FROM user_work_site_scope WHERE user_id = :approver AND tenant_id = :tenant
            ),
            inbox AS (
                SELECT jo.entry_record_id, j.user_id, j.d, j.entry_at, j.exit_at, j.entry_site_id,
                       jo.outside_min, jo.payable_min
                FROM journey_overtime jo
                JOIN journey j ON j.user_id = jo.user_id AND j.journey_no = jo.journey_no
                WHERE jo.requires_approval AND jo.payable_min > 0 AND j.exit_at IS NOT NULL
                  AND (NOT EXISTS (SELECT 1 FROM scope) OR j.entry_site_id IN (SELECT work_site_id FROM scope))
            )
            SELECT i.entry_record_id, i.user_id, i.d, i.entry_at, i.exit_at,
                   round(i.outside_min)::int AS outside_min, round(i.payable_min)::int AS payable_min,
                   u.employee_code, trim(concat(u.first_name, ' ', u.last_name)) AS employee_name,
                   ws.name AS site_name,
                   COALESCE(oa.status, 'PENDING') AS status, oa.approved_minutes, oa.note, oa.decided_at,
                   nullif(trim(concat(du.first_name, ' ', du.last_name)), '') AS decided_by
            FROM inbox i
            JOIN users u ON u.id = i.user_id
            LEFT JOIN work_sites ws ON ws.id = i.entry_site_id
            LEFT JOIN overtime_approvals oa ON oa.tenant_id = :tenant AND oa.entry_record_id = i.entry_record_id
            LEFT JOIN users du ON du.id = oa.decided_by
            WHERE (:status = 'ALL' OR COALESCE(oa.status, 'PENDING') = :status)
              AND (CAST(:entry AS uuid) IS NULL OR i.entry_record_id = CAST(:entry AS uuid))
            ORDER BY i.entry_at DESC
            LIMIT %d
            """.formatted(MAX_ROWS);

    private final NamedParameterJdbcTemplate named;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public OvertimeApprovalService(NamedParameterJdbcTemplate named, JdbcTemplate jdbc,
                                   ApplicationEventPublisher events) {
        this.named = named;
        this.jdbc = jdbc;
        this.events = events;
    }

    /** Jornadas con extra por aprobar (o ya decididas) cuya ENTRADA cae en el rango. */
    @Transactional(readOnly = true)
    public List<OvertimeApprovalRow> list(UUID tenantId, UUID approverId, LocalDate from, LocalDate to, String status) {
        if (to.isBefore(from)) {
            throw new DomainException("INVALID_DATE_RANGE", "La fecha de fin no puede ser anterior a la de inicio");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
            throw new DomainException("OVERTIME_RANGE_TOO_LONG", "El rango admite como máximo " + MAX_DAYS + " días");
        }
        String st = status == null || status.isBlank() ? "PENDING" : status.toUpperCase();
        if (!STATUSES.contains(st)) {
            throw new DomainException("INVALID_STATUS", "Estado no válido");
        }
        return query(tenantId, approverId, from, to, st, null);
    }

    /** Pendientes de los últimos 35 días, para el aviso del menú. */
    @Transactional(readOnly = true)
    public int pendingCount(UUID tenantId, UUID approverId) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC).plusDays(1);
        return query(tenantId, approverId, today.minusDays(35), today, "PENDING", null).size();
    }

    /**
     * Aprueba o rechaza el extra de las jornadas indicadas. {@code approvedMinutes} solo con una
     * jornada: aprueba menos de lo calculado. Se puede cambiar una decisión ya tomada.
     */
    @Transactional
    public List<OvertimeApprovalRow> decide(UUID tenantId, UUID approverId, List<UUID> entryRecordIds,
                                            String decision, Integer approvedMinutes, String note) {
        if (entryRecordIds == null || entryRecordIds.isEmpty() || entryRecordIds.size() > MAX_BATCH) {
            throw new DomainException("INVALID_OVERTIME_DECISION", "Selecciona entre 1 y " + MAX_BATCH + " registros");
        }
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw new DomainException("INVALID_OVERTIME_DECISION", "Decisión no válida");
        }
        if (approvedMinutes != null && (entryRecordIds.size() != 1 || !"APPROVED".equals(decision))) {
            throw new DomainException("INVALID_OVERTIME_DECISION", "Los minutos se ajustan de uno en uno al aprobar");
        }
        String cleanNote = note == null || note.isBlank() ? null : note.trim();
        if (cleanNote != null && cleanNote.length() > 500) {
            throw new DomainException("INVALID_OVERTIME_DECISION", "La nota admite como máximo 500 caracteres");
        }

        Set<UUID> ids = new LinkedHashSet<>(entryRecordIds);
        List<OvertimeApprovalRow> out = new java.util.ArrayList<>();
        List<OvertimeDecided.Item> items = new java.util.ArrayList<>();
        for (UUID id : ids) {
            OvertimeApprovalRow row = find(tenantId, approverId, id);
            if (row.userId().equals(approverId)) {
                throw new DomainException("OVERTIME_SELF_APPROVAL", "No puedes decidir sobre tu propio tiempo extra");
            }
            Integer minutes = null;
            if ("APPROVED".equals(decision)) {
                minutes = approvedMinutes != null ? approvedMinutes : row.payableMinutes();
                if (minutes < 1 || minutes > row.payableMinutes()) {
                    throw new DomainException("INVALID_OVERTIME_MINUTES",
                            "Aprueba entre 1 y " + row.payableMinutes() + " minutos");
                }
            }
            jdbc.update("""
                    INSERT INTO overtime_approvals (tenant_id, user_id, entry_record_id, work_date, status,
                           computed_minutes, approved_minutes, note, decided_by, decided_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                    ON CONFLICT (tenant_id, entry_record_id) DO UPDATE SET
                           status = EXCLUDED.status,
                           computed_minutes = EXCLUDED.computed_minutes,
                           approved_minutes = EXCLUDED.approved_minutes,
                           note = EXCLUDED.note,
                           decided_by = EXCLUDED.decided_by,
                           decided_at = now()
                    """, tenantId, row.userId(), id, row.workDate(), decision, row.payableMinutes(), minutes,
                    cleanNote, approverId);
            out.add(find(tenantId, approverId, id));
            items.add(new OvertimeDecided.Item(row.userId(), row.workDate(), row.payableMinutes(), minutes));
        }
        // Aviso al colaborador (correo), tras confirmarse la decisión.
        events.publishEvent(new OvertimeDecided(tenantId, approverId, decision, cleanNote, items));
        return out;
    }

    /** La jornada de esa ENTRADA, con extra que requiere aprobación y dentro del ámbito. */
    private OvertimeApprovalRow find(UUID tenantId, UUID approverId, UUID entryRecordId) {
        List<OffsetDateTime> at = jdbc.query("""
                SELECT COALESCE(event_time, server_time) FROM attendance_records
                WHERE tenant_id = ? AND id = ? AND event_type = 'ENTRADA' AND status = 'ACCEPTED'
                """, (rs, i) -> rs.getObject(1, OffsetDateTime.class), tenantId, entryRecordId);
        if (at.isEmpty()) {
            throw new DomainException("OVERTIME_NOT_FOUND", "Ese tiempo extra ya no está en la bandeja");
        }
        // Cualquier zona cae a un día de la fecha UTC: basta un rango de tres días.
        LocalDate utc = at.get(0).withOffsetSameInstant(ZoneOffset.UTC).toLocalDate();
        List<OvertimeApprovalRow> rows = query(tenantId, approverId, utc.minusDays(1), utc.plusDays(1), "ALL",
                entryRecordId);
        if (rows.isEmpty()) {
            throw new DomainException("OVERTIME_NOT_FOUND", "Ese tiempo extra ya no está en la bandeja");
        }
        return rows.get(0);
    }

    private List<OvertimeApprovalRow> query(UUID tenantId, UUID approverId, LocalDate from, LocalDate to,
                                            String status, UUID entryRecordId) {
        MapSqlParameterSource params = JourneySegmentsSql.params(tenantId, from, to)
                .addValue("approver", approverId)
                .addValue("status", status)
                .addValue("entry", entryRecordId == null ? null : entryRecordId.toString());
        return named.query(SQL, params, (rs, i) -> {
            int approved = rs.getInt("approved_minutes");
            Integer approvedMinutes = rs.wasNull() ? null : approved;
            return new OvertimeApprovalRow(
                    rs.getObject("entry_record_id", UUID.class),
                    rs.getObject("user_id", UUID.class),
                    rs.getString("employee_code") != null ? rs.getString("employee_code") : "—",
                    rs.getString("employee_name"),
                    rs.getString("site_name"),
                    rs.getObject("d", LocalDate.class),
                    rs.getObject("entry_at", OffsetDateTime.class),
                    rs.getObject("exit_at", OffsetDateTime.class),
                    rs.getInt("outside_min"),
                    rs.getInt("payable_min"),
                    rs.getString("status"),
                    approvedMinutes,
                    rs.getString("note"),
                    rs.getString("decided_by"),
                    rs.getObject("decided_at", OffsetDateTime.class));
        });
    }
}
