package com.condor.nexussoft.timeclock.notifications.infrastructure.persistence;

import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.NotificationRepositoryPort;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Tabla {@code notifications} (V8). Ruta y referencia del aviso viajan en {@code payload}. */
@Repository
public class NotificationPersistenceAdapter implements NotificationRepositoryPort {

    private static final String COLUMNS = "id, tenant_id, user_id, channel, type, title, body, status, created_at, "
            + "payload->>'link' AS link, payload->>'ref' AS ref";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public NotificationPersistenceAdapter(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private final RowMapper<Notification> mapper = (rs, i) -> new Notification(
            rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getObject("user_id", UUID.class),
            Notification.Channel.valueOf(rs.getString("channel")), rs.getString("type"), rs.getString("title"),
            rs.getString("body"), rs.getString("link"), rs.getString("ref"),
            rs.getTimestamp("created_at").toInstant(), Notification.Status.valueOf(rs.getString("status")));

    @Override
    public Notification save(Notification n) {
        Map<String, String> payload = new LinkedHashMap<>();
        if (n.link() != null) payload.put("link", n.link());
        if (n.ref() != null) payload.put("ref", n.ref());
        jdbc.update("INSERT INTO notifications (id, tenant_id, user_id, channel, type, title, body, payload, status, "
                        + "sent_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?) "
                        + "ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, sent_at = EXCLUDED.sent_at",
                n.id(), n.tenantId(), n.userId(), n.channel().name(), n.type(), cut(n.title(), 200), cut(n.body(), 1000),
                toJson(payload), n.status().name(),
                n.status() == Notification.Status.SENT ? Timestamp.from(Instant.now()) : null,
                Timestamp.from(n.createdAt()));
        return n;
    }

    @Override
    public Paged<Notification> findByUser(UUID tenantId, UUID userId, int page, int size) {
        int p = Math.max(page, 0);
        int s = Math.min(Math.max(size, 1), 100);
        List<Notification> items = jdbc.query("SELECT " + COLUMNS + " FROM notifications "
                + "WHERE tenant_id = ? AND user_id = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                mapper, tenantId, userId, s, (long) p * s);
        Long total = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE tenant_id = ? AND user_id = ?",
                Long.class, tenantId, userId);
        return new Paged<>(items, p, s, total == null ? 0 : total);
    }

    @Override
    public long countUnread(UUID tenantId, UUID userId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM notifications "
                + "WHERE tenant_id = ? AND user_id = ? AND status <> 'READ'", Long.class, tenantId, userId);
        return n == null ? 0 : n;
    }

    @Override
    public boolean markRead(UUID tenantId, UUID userId, UUID id) {
        return jdbc.update("UPDATE notifications SET status = 'READ', read_at = coalesce(read_at, now()) "
                + "WHERE tenant_id = ? AND user_id = ? AND id = ?", tenantId, userId, id) > 0;
    }

    @Override
    public int markAllRead(UUID tenantId, UUID userId) {
        return jdbc.update("UPDATE notifications SET status = 'READ', read_at = now() "
                + "WHERE tenant_id = ? AND user_id = ? AND status <> 'READ'", tenantId, userId);
    }

    @Override
    public boolean existsSince(UUID tenantId, UUID userId, String type, String ref, Instant since) {
        Boolean exists = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM notifications WHERE tenant_id = ? "
                        + "AND user_id = ? AND type = ? AND payload->>'ref' = ? AND created_at >= ?)",
                Boolean.class, tenantId, userId, type, ref, Timestamp.from(since));
        return Boolean.TRUE.equals(exists);
    }

    private String toJson(Map<String, String> payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
