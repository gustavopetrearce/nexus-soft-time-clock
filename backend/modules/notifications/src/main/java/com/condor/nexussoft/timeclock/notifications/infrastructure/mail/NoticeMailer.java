package com.condor.nexussoft.timeclock.notifications.infrastructure.mail;

import com.condor.nexussoft.timeclock.shared.domain.UserNotice;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
 * Manda por correo los avisos al colaborador ({@link UserNotice}). Solo si la decisión se confirma y
 * en un hilo aparte: un SMTP lento o caído no frena a quien decide; el fallo queda en el log y el
 * aviso sigue en la bandeja de la app.
 */
@Component
@EnableConfigurationProperties(NoticeMailProperties.class)
public class NoticeMailer implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(NoticeMailer.class);

    private final JavaMailSender mail;
    private final JdbcTemplate jdbc;
    private final NoticeMailProperties props;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "notice-mail");
        t.setDaemon(true);
        return t;
    });

    public NoticeMailer(JavaMailSender mail, JdbcTemplate jdbc, NoticeMailProperties props) {
        this.mail = mail;
        this.jdbc = jdbc;
        this.props = props;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotice(UserNotice notice) {
        if (!props.enabled()) return;
        executor.execute(() -> send(notice));
    }

    void send(UserNotice notice) {
        Recipient to = recipient(notice.tenantId(), notice.userId());
        if (to == null) return;
        try {
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(props.from());
            helper.setTo(to.email());
            helper.setSubject(notice.title());
            helper.setText(text(notice, to.firstName()), html(notice, to.firstName()));
            mail.send(message);
            log.info("Aviso {} enviado a {}", notice.type(), to.email());
        } catch (MessagingException | RuntimeException e) {
            log.warn("No se pudo enviar el aviso {} a {}: {}", notice.type(), to.email(), e.getMessage());
        }
    }

    record Recipient(String email, String firstName) {
    }

    private Recipient recipient(java.util.UUID tenantId, java.util.UUID userId) {
        try {
            List<Recipient> r = jdbc.query("SELECT email, first_name FROM users WHERE id = ? AND tenant_id = ?",
                    (rs, i) -> new Recipient(rs.getString(1), rs.getString(2)), userId, tenantId);
            return r.isEmpty() || r.get(0).email() == null || r.get(0).email().isBlank() ? null : r.get(0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    String text(UserNotice n, String firstName) {
        String footer = hasText(props.portalUrl()) ? "\nPortal: " + props.portalUrl() + "\n" : "";
        return "Hola " + nonBlank(firstName) + ",\n\n" + n.body() + "\n" + footer
                + "\nTambién lo ves en la app, en Notificaciones.\n\nNexus Time";
    }

    String html(UserNotice n, String firstName) {
        String color = n.type().endsWith("REJECTED") || n.type().endsWith("DENIED") ? "#c62828" : "#3f51b5";
        return """
                <!DOCTYPE html><html lang="es"><body style="margin:0;padding:24px;background:#f4f5f9;font-family:Arial,Helvetica,sans-serif;color:#1f2937">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0"><tr><td align="center">
                <table role="presentation" width="560" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border-radius:12px;padding:32px">
                <tr><td>
                <h1 style="margin:0 0 16px;font-size:20px;color:%s">%s</h1>
                <p style="margin:0 0 16px">Hola %s,</p>
                <p style="margin:0 0 16px">%s</p>
                <p style="margin:24px 0 0;font-size:13px;color:#6b7280">También lo ves en la app, en Notificaciones.</p>
                </td></tr></table>
                </td></tr></table>
                </body></html>
                """.formatted(color, esc(n.title()), esc(nonBlank(firstName)), esc(n.body()));
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, StandardCharsets.UTF_8.name());
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String nonBlank(String s) {
        return hasText(s) ? s.trim() : "";
    }

    @Override
    public void destroy() {
        executor.shutdown();
    }
}
