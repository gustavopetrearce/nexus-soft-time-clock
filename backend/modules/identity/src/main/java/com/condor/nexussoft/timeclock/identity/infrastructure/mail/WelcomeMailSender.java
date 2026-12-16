package com.condor.nexussoft.timeclock.identity.infrastructure.mail;

import com.condor.nexussoft.timeclock.identity.domain.event.UserCreatedWithPassword;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Envía el correo de bienvenida (enlaces de las tiendas, portal, usuario y contraseña) a cada
 * usuario creado. Se dispara solo si la transacción del alta se confirma, y el envío va en un hilo
 * aparte: un SMTP lento o caído no frena ni revierte el alta; el fallo queda en el log.
 */
@Component
@EnableConfigurationProperties(WelcomeMailProperties.class)
public class WelcomeMailSender implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(WelcomeMailSender.class);

    private final JavaMailSender mail;
    private final JdbcTemplate jdbc;
    private final WelcomeMailProperties props;
    /** Un solo hilo: una importación de 1000 usuarios se envía en orden sin saturar el SMTP. */
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "welcome-mail");
        t.setDaemon(true);
        return t;
    });

    public WelcomeMailSender(JavaMailSender mail, JdbcTemplate jdbc, WelcomeMailProperties props) {
        this.mail = mail;
        this.jdbc = jdbc;
        this.props = props;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserCreated(UserCreatedWithPassword event) {
        if (!props.enabled()) return;
        executor.execute(() -> send(event));
    }

    void send(UserCreatedWithPassword event) {
        try {
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(props.from());
            helper.setTo(event.email());
            helper.setSubject("Bienvenido(a) a Nexus Time");
            Company company = company(event.tenantId());
            helper.setText(text(event, company), html(event, company));
            mail.send(message);
            log.info("Correo de bienvenida enviado a {}", event.email());
        } catch (MessagingException | RuntimeException e) {
            log.warn("No se pudo enviar el correo de bienvenida a {}: {}", event.email(), e.getMessage());
        }
    }

    /** Nombre y código de la empresa; el código hace falta al entrar si el correo está en varias. */
    record Company(String name, String code) {}

    private Company company(UUID tenantId) {
        try {
            List<Company> found = jdbc.query("SELECT name, code FROM companies WHERE id = ?",
                    (rs, i) -> new Company(rs.getString("name"), rs.getString("code")), tenantId);
            return found.isEmpty() ? null : found.get(0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    String text(UserCreatedWithPassword e, Company company) {
        StringBuilder sb = new StringBuilder();
        sb.append("Hola ").append(nonBlank(e.firstName(), "")).append(",\n\n");
        sb.append(company == null ? "Se creó tu cuenta en Nexus Time"
                : "Se creó tu cuenta en Nexus Time para " + company.name()).append(", la aplicación para registrar tu asistencia.\n\n");
        sb.append("1. Descarga la aplicación:\n");
        if (hasText(props.androidUrl())) sb.append("   Android (Google Play): ").append(props.androidUrl()).append('\n');
        if (hasText(props.iosUrl())) sb.append("   iPhone (App Store): ").append(props.iosUrl()).append('\n');
        sb.append("\n2. Entra con estos datos:\n");
        sb.append("   Usuario: ").append(e.email()).append('\n');
        sb.append("   Contraseña: ").append(e.password()).append('\n');
        if (company != null) sb.append("   Código de empresa: ").append(company.code()).append(" (solo si te lo pide)\n");
        sb.append('\n');
        if (hasText(props.portalUrl())) sb.append("También puedes entrar desde el portal web: ").append(props.portalUrl()).append("\n\n");
        sb.append("Por tu seguridad, no compartas tu contraseña.\n\nNexus Time");
        return sb.toString();
    }

    String html(UserCreatedWithPassword e, Company company) {
        String name = esc(nonBlank(e.firstName(), ""));
        String intro = company == null ? "Se creó tu cuenta en <b>Nexus Time</b>"
                : "Se creó tu cuenta en <b>Nexus Time</b> para <b>" + esc(company.name()) + "</b>";
        String codeRow = company == null ? ""
                : "<tr><td style=\"color:#6b7280\">Código de empresa</td><td><b>" + esc(company.code())
                  + "</b> <span style=\"color:#6b7280;font-size:13px\">(solo si te lo pide)</span></td></tr>";
        StringBuilder stores = new StringBuilder();
        if (hasText(props.androidUrl())) stores.append(button(props.androidUrl(), "Descargar para Android"));
        if (hasText(props.iosUrl())) stores.append(button(props.iosUrl(), "Descargar para iPhone"));
        String portal = hasText(props.portalUrl())
                ? "<p style=\"margin:16px 0 0\">También puedes entrar desde el portal web: <a href=\"" + esc(props.portalUrl())
                  + "\" style=\"color:#3949ab\">" + esc(props.portalUrl()) + "</a></p>"
                : "";
        return """
                <!DOCTYPE html><html lang="es"><body style="margin:0;padding:24px;background:#f4f5f9;font-family:Arial,Helvetica,sans-serif;color:#1f2937">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0"><tr><td align="center">
                <table role="presentation" width="560" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border-radius:12px;padding:32px">
                <tr><td>
                <h1 style="margin:0 0 16px;font-size:22px;color:#3949ab">¡Bienvenido(a), %s!</h1>
                <p style="margin:0 0 16px">%s, la aplicación para registrar tu asistencia.</p>
                <h2 style="margin:24px 0 8px;font-size:16px">1. Descarga la aplicación</h2>
                <p style="margin:0">%s</p>
                <h2 style="margin:24px 0 8px;font-size:16px">2. Entra con estos datos</h2>
                <table role="presentation" cellspacing="0" cellpadding="8" style="background:#f4f5f9;border-radius:8px;width:100%%">
                <tr><td style="width:110px;color:#6b7280">Usuario</td><td><b>%s</b></td></tr>
                <tr><td style="color:#6b7280">Contraseña</td><td><b style="font-family:Consolas,monospace">%s</b></td></tr>
                %s
                </table>
                %s
                <p style="margin:24px 0 0;font-size:13px;color:#6b7280">Por tu seguridad, no compartas tu contraseña.</p>
                </td></tr></table>
                </td></tr></table>
                </body></html>
                """.formatted(name, intro, stores, esc(e.email()), esc(e.password()), codeRow, portal);
    }

    private static String button(String url, String label) {
        return "<a href=\"" + esc(url) + "\" style=\"display:inline-block;margin:4px 8px 4px 0;padding:10px 18px;"
                + "background:#3949ab;color:#ffffff;text-decoration:none;border-radius:8px;font-weight:bold\">"
                + esc(label) + "</a>";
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
