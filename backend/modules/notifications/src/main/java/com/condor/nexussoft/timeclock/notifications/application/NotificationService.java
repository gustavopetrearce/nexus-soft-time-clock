package com.condor.nexussoft.timeclock.notifications.application;

import com.condor.nexussoft.timeclock.hr.domain.event.HrRequestEvent;
import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.notifications.domain.port.in.NotificationUseCase;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.NotificationRepositoryPort;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.PushSenderPort;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.RecipientDirectoryPort;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Avisos del sistema (RF-27). Al colaborador: registro rechazado, permiso o vacaciones resueltos y
 * tiempo extra decidido. A quien aprueba o supervisa: solicitudes nuevas de permisos y vacaciones,
 * y registros con señales de fraude de su gente. Cada aviso queda en la bandeja del usuario
 * (portal) y se intenta por push.
 */
@Service
public class NotificationService implements NotificationUseCase {

    /** Rechazos que sugieren fraude: estos sí se avisan a supervisión. */
    static final Set<String> SUSPICIOUS = Set.of("FRAUD_MOCK_LOCATION", "FRAUD_ROOTED_DEVICE",
            "FRAUD_GPS_SPOOF_APP", "REPLAY_DETECTED", "UNTRUSTED_DEVICE");
    /** Un mismo colaborador sospechoso se avisa a cada supervisor como mucho una vez en este lapso. */
    static final Duration SUSPICIOUS_COOLDOWN = Duration.ofHours(12);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final NotificationRepositoryPort notifications;
    private final PushSenderPort push;
    private final RecipientDirectoryPort directory;

    public NotificationService(NotificationRepositoryPort notifications, PushSenderPort push,
                               RecipientDirectoryPort directory) {
        this.notifications = notifications;
        this.push = push;
        this.directory = directory;
    }

    // --- envío ------------------------------------------------------------------------------

    private void deliver(Notification n) {
        boolean sent = push.send(n.userId(), n.title(), n.body());
        if (sent) {
            n.markSent();
        } else {
            n.markFailed();
        }
        notifications.save(n);
    }

    private void toUser(UUID tenantId, UUID userId, String type, String title, String body, String link) {
        deliver(Notification.create(tenantId, userId, Notification.Channel.PUSH, type, title, body, link, null));
    }

    private void toHolders(UUID tenantId, String permission, UUID workSiteId, UUID exclude, String type,
                           String title, String body, String link) {
        for (UUID to : directory.holdersOf(tenantId, permission, workSiteId, exclude)) {
            deliver(Notification.create(tenantId, to, Notification.Channel.INAPP, type, title, body, link, null));
        }
    }

    // --- registros rechazados ---------------------------------------------------------------

    @Override
    @Transactional
    public void notifyRejectedAttendance(UUID tenantId, UUID userId, String reason) {
        deliver(Notification.forRejectedAttendance(tenantId, userId, reasonText(reason)));
    }

    @Override
    @Transactional
    public void onAttendanceRejected(UUID tenantId, UUID attendanceId, UUID userId, String reason) {
        notifyRejectedAttendance(tenantId, userId, reason);
        if (!SUSPICIOUS.contains(reason)) return;
        UUID site = attendanceId == null ? null : directory.workSiteOfRecord(tenantId, attendanceId).orElse(null);
        String who = name(tenantId, userId);
        Instant since = Instant.now().minus(SUSPICIOUS_COOLDOWN);
        for (UUID to : directory.holdersOf(tenantId, "attendance:read", site, userId)) {
            if (notifications.existsSince(tenantId, to, "ATTENDANCE_SUSPICIOUS", userId.toString(), since)) continue;
            deliver(Notification.create(tenantId, to, Notification.Channel.INAPP, "ATTENDANCE_SUSPICIOUS",
                    "Registro sospechoso",
                    "Se rechazó un registro de " + who + ": " + reasonText(reason) + ". Revisa sus registros.",
                    "/attendance-events", userId.toString()));
        }
    }

    static String reasonText(String reason) {
        if (reason == null) return "motivo no indicado";
        return switch (reason) {
            case "INVALID_QR" -> "QR inválido o vencido";
            case "OUT_OF_GEOFENCE" -> "fuera de la geocerca";
            case "LOW_GPS_ACCURACY" -> "precisión de GPS insuficiente";
            case "GPS_UNAVAILABLE" -> "GPS no disponible";
            case "OUT_OF_SCHEDULE" -> "fuera de horario";
            case "FRAUD_MOCK_LOCATION" -> "ubicación simulada";
            case "FRAUD_ROOTED_DEVICE" -> "dispositivo modificado (root/jailbreak)";
            case "FRAUD_GPS_SPOOF_APP" -> "app para falsear el GPS";
            case "REPLAY_DETECTED" -> "registro repetido";
            case "UNTRUSTED_DEVICE" -> "dispositivo no autorizado";
            case "INVALID_SEQUENCE" -> "secuencia de registros inválida";
            case "PHOTO_REQUIRED" -> "falta la foto";
            case "BIOMETRIC_REQUIRED" -> "falta la verificación biométrica";
            default -> reason;
        };
    }

    // --- permisos y vacaciones --------------------------------------------------------------

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onHrRequest(HrRequestEvent e) {
        boolean permit = "PERMIT".equals(e.kind());
        String what = permit ? permitText(e.detail()) : "Vacaciones";
        String period = period(e);
        switch (e.action()) {
            case "REQUESTED" -> toHolders(e.tenantId(), permit ? "permit:manage" : "vacation:approve", null,
                    e.userId(), permit ? "PERMIT_REQUESTED" : "VACATION_REQUESTED",
                    permit ? "Nueva solicitud de permiso" : "Nueva solicitud de vacaciones",
                    name(e.tenantId(), e.userId()) + " solicita " + lower(what) + " · " + period + ".",
                    permit ? "/permits" : "/vacations");
            case "CANCELLATION_REQUESTED" -> toHolders(e.tenantId(), "vacation:approve", null, e.userId(),
                    "VACATION_CANCELLATION_REQUESTED", "Cancelación de vacaciones por revisar",
                    name(e.tenantId(), e.userId()) + " pide cancelar sus vacaciones · " + period
                            + (blank(e.note()) ? "." : ". Motivo: " + e.note()),
                    "/vacations");
            case "APPROVED", "REJECTED", "CANCELLATION_ACCEPTED", "CANCELLATION_REJECTED" -> {
                if (e.userId().equals(e.actorId())) return;
                String verb = switch (e.action()) {
                    case "APPROVED" -> "fue aprobada";
                    case "REJECTED" -> "fue rechazada";
                    case "CANCELLATION_ACCEPTED" -> "quedó cancelada, como pediste";
                    default -> "no se canceló";
                };
                String subject = permit ? "Tu solicitud de " + lower(what) : "Tu solicitud de vacaciones";
                toUser(e.tenantId(), e.userId(), (permit ? "PERMIT_" : "VACATION_") + e.action(),
                        subject + " " + verb.split(",")[0],
                        subject + " (" + period + ") " + verb + "."
                                + (blank(e.note()) ? "" : " Nota: " + e.note()),
                        null);
            }
            default -> { }
        }
    }

    private static String period(HrRequestEvent e) {
        String p = e.endDate() == null || e.endDate().equals(e.startDate())
                ? e.startDate().format(DAY)
                : e.startDate().format(DAY) + " al " + e.endDate().format(DAY);
        if (e.timeAt() != null) p += " a las " + e.timeAt().toString();
        if ("VACATION".equals(e.kind()) || (e.detail() != null && e.detail().startsWith("ABSENCE"))) {
            p += " (" + e.days() + (e.days() == 1 ? " día)" : " días)");
        }
        return p;
    }

    /** «LATE_ARRIVAL/FAMILIAR» → «Entrada tarde por asunto familiar». */
    static String permitText(String detail) {
        if (detail == null) return "Permiso";
        String[] parts = detail.split("/");
        String type = switch (parts[0]) {
            case "LATE_ARRIVAL" -> "Entrada tarde";
            case "EARLY_DEPARTURE" -> "Salida temprano";
            case "ABSENCE" -> "Falta";
            default -> "Permiso";
        };
        if (parts.length < 2) return type;
        String reason = switch (parts[1]) {
            case "PERSONAL" -> "motivo personal";
            case "MEDICO" -> "cita médica";
            case "FAMILIAR" -> "asunto familiar";
            case "TRAMITE" -> "trámite";
            case "INCAPACIDAD" -> "incapacidad";
            default -> "otro motivo";
        };
        return type + " por " + reason;
    }

    // --- tiempo extra -----------------------------------------------------------------------

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onOvertimeDecided(OvertimeDecided e) {
        boolean approved = "APPROVED".equals(e.decision());
        Map<UUID, List<OvertimeDecided.Item>> byUser = new LinkedHashMap<>();
        for (OvertimeDecided.Item item : e.items()) {
            byUser.computeIfAbsent(item.userId(), k -> new ArrayList<>()).add(item);
        }
        for (var entry : byUser.entrySet()) {
            if (entry.getKey().equals(e.approverId())) continue;
            List<String> days = entry.getValue().stream()
                    .sorted(Comparator.comparing(OvertimeDecided.Item::workDate))
                    .map(i -> i.workDate().format(DAY) + " " + detail(i)).toList();
            toUser(e.tenantId(), entry.getKey(), approved ? "OVERTIME_APPROVED" : "OVERTIME_REJECTED",
                    approved ? "Tu tiempo extra fue aprobado" : "Tu tiempo extra fue rechazado",
                    String.join("; ", days) + "." + (blank(e.note()) ? "" : " Nota: " + e.note()),
                    null);
        }
    }

    private static String detail(OvertimeDecided.Item i) {
        if (i.approvedMinutes() == null) return "(" + minutes(i.payableMinutes()) + ", no se pagará)";
        return i.approvedMinutes() == i.payableMinutes()
                ? "(" + minutes(i.approvedMinutes()) + ")"
                : "(" + minutes(i.approvedMinutes()) + " de " + minutes(i.payableMinutes()) + ")";
    }

    static String minutes(int m) {
        int h = m / 60;
        int r = m % 60;
        if (h == 0) return r + " min";
        return r == 0 ? h + " h" : h + " h " + r + " min";
    }

    // --- bandeja ----------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Paged<Notification> list(UUID tenantId, UUID userId, int page, int size) {
        return notifications.findByUser(tenantId, userId, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(UUID tenantId, UUID userId) {
        return notifications.countUnread(tenantId, userId);
    }

    @Override
    @Transactional
    public boolean markRead(UUID tenantId, UUID userId, UUID id) {
        return notifications.markRead(tenantId, userId, id);
    }

    @Override
    @Transactional
    public int markAllRead(UUID tenantId, UUID userId) {
        return notifications.markAllRead(tenantId, userId);
    }

    // --- utilidades -------------------------------------------------------------------------

    private String name(UUID tenantId, UUID userId) {
        return directory.displayName(tenantId, userId).orElse("Un colaborador");
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
