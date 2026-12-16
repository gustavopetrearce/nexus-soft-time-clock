package com.condor.nexussoft.timeclock.identity.infrastructure.mail;

import com.condor.nexussoft.timeclock.identity.domain.event.UserCreatedWithPassword;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WelcomeMailSenderTest {

    private static final UUID TENANT = UUID.randomUUID();
    private final JavaMailSender mail = mock(JavaMailSender.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final UserCreatedWithPassword event =
            new UserCreatedWithPassword(TENANT, UUID.randomUUID(), "ana@empresa.com", "Ana <b>", "Xy7#pQ2m");

    private WelcomeMailSender sender(boolean enabled) {
        return new WelcomeMailSender(mail, jdbc, new WelcomeMailProperties(enabled, "Nexus Time <no-reply@x.com>",
                "https://nexustime.example.com", "https://play.example/app", "https://apps.example/app"));
    }

    @Test
    void apagadoNoEnviaNada() {
        sender(false).onUserCreated(event);
        verifyNoInteractions(mail);
    }

    @Test
    void elCorreoLlevaTiendasPortalUsuarioYContrasena() throws Exception {
        when(mail.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        when(jdbc.query(any(String.class), any(RowMapper.class), eq(TENANT)))
                .thenReturn(List.of(new WelcomeMailSender.Company("MAX-POINT", "MXP")));

        sender(true).send(event);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail).send(sent.capture());
        MimeMessage m = sent.getValue();
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("ana@empresa.com");
        assertThat(m.getSubject()).contains("Bienvenido");
    }

    @Test
    void textoYHtmlIncluyenLosDatosYEscapanElNombre() {
        WelcomeMailSender s = sender(true);
        WelcomeMailSender.Company company = new WelcomeMailSender.Company("MAX-POINT", "MXP");
        String text = s.text(event, company);
        assertThat(text).contains("MAX-POINT", "Código de empresa: MXP", "https://play.example/app", "https://apps.example/app",
                "https://nexustime.example.com", "ana@empresa.com", "Xy7#pQ2m");

        String html = s.html(event, company);
        assertThat(html).contains("MXP", "https://play.example/app", "https://apps.example/app", "Xy7#pQ2m", "Ana &lt;b&gt;")
                .doesNotContain("Ana <b>");
    }

    @Test
    void unFalloDelSmtpNoSePropaga() {
        when(mail.createMimeMessage()).thenThrow(new IllegalStateException("smtp caído"));
        sender(true).send(event);
        verify(mail, never()).send(any(MimeMessage.class));
    }

    @Test
    void elEventoNoImprimeLaContrasena() {
        assertThat(event.toString()).doesNotContain("Xy7#pQ2m");
    }
}
