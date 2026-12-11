package com.condor.nexussoft.timeclock.reporting.infrastructure.mail;

import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

/**
 * Avisa por correo al colaborador cuando un supervisor aprueba o rechaza su tiempo extra (V44).
 * Un correo por persona y decisión, aunque se decidan varios días a la vez. Se envía solo si la
 * decisión se confirma y en un hilo aparte: un SMTP lento o caído no frena la bandeja; el fallo
 * queda en el log.
 */
@Component
@EnableConfigurationProperties(OvertimeMailProperties.class)
public class OvertimeDecisionMailer implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(OvertimeDecisionMailer.class);
    private static final Locale ES = Locale.forLanguageTag("es-MX");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JavaMailSender mail;
    private final JdbcTemplate jdbc;
    private final OvertimeMailProperties props;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "overtime-mail");
        t.setDaemon(true);
        return t;
    });

    public OvertimeDecisionMailer(JavaMailSender mail, JdbcTemplate jdbc, OvertimeMailProperties props) {
        this.mail = mail;
        this.jdbc = jdbc;
        this.props = props;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDecided(OvertimeDecided event) {
        if (!props.enabled()) return;
        executor.execute(() -> sendAll(event));
    }

    void sendAll(OvertimeDecided event) {
        Map<UUID, List<OvertimeDecided.Item>> byUser = new LinkedHashMap<>();
        for (OvertimeDecided.Item item : event.items()) {
            byUser.computeIfAbsent(item.userId(), k -> new java.util.ArrayList<>()).add(item);
        }
        String approver = name(event.approverId());
        for (var entry : byUser.entrySet()) {
            Recipient to = recipient(entry.getKey());
            if (to == null) continue;
            List<OvertimeDecided.Item> items = entry.getValue().stream()
                    .sorted(Comparator.comparing(OvertimeDecided.Item::workDate)).toList();
            try {
                MimeMessage message = mail.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
                helper.setFrom(props.from());
                helper.setTo(to.email());
                helper.setSubject(subject(event.decision()));
                helper.setText(text(event, to.firstName(), approver, items), html(event, to.firstName(), approver, items));
                mail.send(message);
                log.info("Aviso de tiempo extra {} enviado a {}", event.decision(), to.email());
            } catch (MessagingException | RuntimeException e) {
                log.warn("No se pudo enviar el aviso de tiempo extra a {}: {}", to.email(), e.getMessage());
            }
        }
    }

    record Recipient(String email, String firstName) {
    }

    private Recipient recipient(UUID userId) {
        try {
            List<Recipient> r = jdbc.query("SELECT email, first_name FROM users WHERE id = ?",
                    (rs, i) -> new Recipient(rs.getString(1), rs.getString(2)), userId);
            return r.isEmpty() || r.get(0).email() == null || r.get(0).email().isBlank() ? null : r.get(0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String name(UUID userId) {
        try {
            List<String> r = jdbc.queryForList(
                    "SELECT trim(concat(first_name, ' ', last_name)) FROM users WHERE id = ?", String.class, userId);
            return r.isEmpty() || r.get(0).isBlank() ? null : r.get(0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String subject(String decision) {
        return "APPROVED".equals(decision) ? "Tu tiempo extra fue aprobado" : "Tu tiempo extra fue rechazado";
    }

    static String verb(String decision) {
        return "APPROVED".equals(decision) ? "aprobó" : "rechazó";
    }

    /** «lunes 24/08/2026». */
    static String day(java.time.LocalDate d) {
        return d.getDayOfWeek().getDisplayName(TextStyle.FULL, ES) + " " + d.format(DAY);
    }

    /** «1 h 30 min», «45 min». */
    static String minutes(int m) {
        int h = m / 60;
        int r = m % 60;
        if (h == 0) return r + " min";
        return r == 0 ? h + " h" : h + " h " + r + " min";
    }

    static String detail(OvertimeDecided.Item i) {
        if (i.approvedMinutes() == null) {
            return minutes(i.payableMinutes()) + " (no se pagará)";
        }
        return i.approvedMinutes() == i.payableMinutes()
                ? minutes(i.approvedMinutes())
                : minutes(i.approvedMinutes()) + " de " + minutes(i.payableMinutes());
    }

    String text(OvertimeDecided e, String firstName, String approver, List<OvertimeDecided.Item> items) {
        StringBuilder sb = new StringBuilder();
        sb.append("Hola ").append(nonBlank(firstName, "")).append(",\n\n");
        sb.append(approver == null ? "Tu supervisor" : approver).append(' ').append(verb(e.decision()))
                .append(items.size() == 1 ? " tu tiempo extra:\n\n" : " tu tiempo extra de estos días:\n\n");
        for (OvertimeDecided.Item i : items) {
            sb.append("  • ").append(day(i.workDate())).append(": ").append(detail(i)).append('\n');
        }
        if (hasText(e.note())) sb.append("\nNota: ").append(e.note()).append('\n');
        if (hasText(props.portalUrl())) sb.append("\nPortal: ").append(props.portalUrl()).append('\n');
        sb.append("\nSi tienes dudas, habla con tu supervisor.\n\nNexus Time");
        return sb.toString();
    }

    String html(OvertimeDecided e, String firstName, String approver, List<OvertimeDecided.Item> items) {
        boolean approved = "APPROVED".equals(e.decision());
        StringBuilder rows = new StringBuilder();
        for (OvertimeDecided.Item i : items) {
            rows.append("<tr><td style=\"padding:8px;border-bottom:1px solid #e5e7eb\">")
                .append(esc(day(i.workDate()))).append("</td><td style=\"padding:8px;border-bottom:1px solid #e5e7eb;text-align:right\"><b>")
                .append(esc(detail(i))).append("</b></td></tr>");
        }
        String note = hasText(e.note())
                ? "<p style=\"margin:16px 0 0;padding:12px;background:#f4f5f9;border-radius:8px\"><b>Nota:</b> " + esc(e.note()) + "</p>"
                : "";
        return """
                <!DOCTYPE html><html lang="es"><body style="margin:0;padding:24px;background:#f4f5f9;font-family:Arial,Helvetica,sans-serif;color:#1f2937">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0"><tr><td align="center">
                <table role="presentation" width="560" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border-radius:12px;padding:32px">
                <tr><td>
                <h1 style="margin:0 0 16px;font-size:20px;color:%s">%s</h1>
                <p style="margin:0 0 16px">Hola %s, %s %s %s</p>
                <table role="presentation" cellspacing="0" cellpadding="0" style="width:100%%">%s</table>
                %s
                <p style="margin:24px 0 0;font-size:13px;color:#6b7280">Si tienes dudas, habla con tu supervisor.</p>
                </td></tr></table>
                </td></tr></table>
                </body></html>
                """.formatted(approved ? "#2e7d32" : "#c62828", esc(subject(e.decision())),
                esc(nonBlank(firstName, "")), esc(approver == null ? "tu supervisor" : approver), verb(e.decision()),
                items.size() == 1 ? "tu tiempo extra:" : "tu tiempo extra de estos días:", rows, note);
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, StandardCharsets.UTF_8.name());
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String nonBlank(String s, String fallback) {
        return hasText(s) ? s.trim() : fallback;
    }

    @Override
    public void destroy() {
        executor.shutdown();
    }
}
