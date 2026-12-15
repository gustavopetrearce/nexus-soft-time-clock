package com.condor.nexussoft.timeclock.notifications.domain;

import com.condor.nexussoft.timeclock.shared.domain.UserNotice;

import java.time.Instant;
import java.util.UUID;

/**
 * Notificación a un usuario. Canal PUSH/EMAIL/INAPP; ciclo PENDING→SENT/FAILED y READ cuando el
 * usuario la abre. {@code link} es la ruta del portal donde se atiende (p. ej. {@code /permits});
 * {@code ref} agrupa avisos repetidos (p. ej. el colaborador de un registro sospechoso).
 */
public class Notification {

    public enum Channel { PUSH, EMAIL, INAPP }

    public enum Status { PENDING, SENT, FAILED, READ }

    private final UUID id;
    private final UUID tenantId;
    private final UUID userId;
    private final Channel channel;
    private final String type;
    private final String title;
    private final String body;
    private final String link;
    private final String ref;
    private final Instant createdAt;
    private Status status;

    public Notification(UUID id, UUID tenantId, UUID userId, Channel channel, String type, String title,
                        String body, String link, String ref, Instant createdAt, Status status) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.channel = channel;
        this.type = type;
        this.title = title;
        this.body = body;
        this.link = link;
        this.ref = ref;
        this.createdAt = createdAt;
        this.status = status;
    }

    public static Notification create(UUID tenantId, UUID userId, Channel channel, String type, String title,
                                      String body, String link, String ref) {
        return new Notification(UUID.randomUUID(), tenantId, userId, channel, type, title, body, link, ref,
                Instant.now(), Status.PENDING);
    }

    public static Notification forRejectedAttendance(UUID tenantId, UUID userId, String reason) {
        return create(tenantId, userId, Channel.PUSH, "ATTENDANCE_REJECTED", "Registro rechazado",
                "Tu registro de asistencia fue rechazado: " + reason, null, null);
    }

    /** Aviso de algo suyo que se decidió (UserNotice): queda en la bandeja y se da por entregado. */
    public static Notification inApp(UserNotice notice) {
        return new Notification(UUID.randomUUID(), notice.tenantId(), notice.userId(), Channel.INAPP, notice.type(),
                notice.title(), notice.body(), null, null, Instant.now(), Status.SENT);
    }

    public void markSent() {
        this.status = Status.SENT;
    }

    public void markFailed() {
        this.status = Status.FAILED;
    }

    public boolean read() {
        return status == Status.READ;
    }

    public UUID id() { return id; }
    public UUID tenantId() { return tenantId; }
    public UUID userId() { return userId; }
    public Channel channel() { return channel; }
    public String type() { return type; }
    public String title() { return title; }
    public String body() { return body; }
    public String link() { return link; }
    public String ref() { return ref; }
    public Instant createdAt() { return createdAt; }
    public Status status() { return status; }
}
