package com.condor.nexussoft.timeclock.reporting.infrastructure.mail;

import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OvertimeDecisionMailerTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 8, 24);

    private final JavaMailSender mail = mock(JavaMailSender.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final OvertimeDecisionMailer mailer =
            new OvertimeDecisionMailer(mail, jdbc, new OvertimeMailProperties(true, "Nexus <n@x.com>", null));

    @Test
    void formatos() {
        assertThat(OvertimeDecisionMailer.day(LUNES)).isEqualTo("lunes 24/08/2026");
        assertThat(OvertimeDecisionMailer.minutes(45)).isEqualTo("45 min");
        assertThat(OvertimeDecisionMailer.minutes(90)).isEqualTo("1 h 30 min");
        assertThat(OvertimeDecisionMailer.detail(new OvertimeDecided.Item(null, LUNES, 60, 30))).isEqualTo("30 min de 1 h");
        assertThat(OvertimeDecisionMailer.detail(new OvertimeDecided.Item(null, LUNES, 60, null)))
                .isEqualTo("1 h (no se pagará)");
    }

    @Test
    void textoDeAprobacionConVariosDiasYNota() {
        OvertimeDecided e = new OvertimeDecided(null, null, "APPROVED", "Cierre de mes", List.of(
                new OvertimeDecided.Item(null, LUNES, 60, 60),
                new OvertimeDecided.Item(null, LUNES.plusDays(1), 90, 60)));
        String text = mailer.text(e, "Ada", "Grace Hopper", e.items());
        assertThat(text).contains("Hola Ada", "Grace Hopper aprobó tu tiempo extra de estos días",
                "lunes 24/08/2026: 1 h", "martes 25/08/2026: 1 h de 1 h 30 min", "Nota: Cierre de mes");
        assertThat(mailer.html(e, "Ada<script>", "Grace", e.items())).doesNotContain("<script>");
    }

    @Test
    @SuppressWarnings("unchecked")
    void unCorreoPorPersona() {
        UUID ada = UUID.randomUUID();
        UUID alan = UUID.randomUUID();
        when(mail.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(ada)))
                .thenReturn(List.of(new OvertimeDecisionMailer.Recipient("ada@x.com", "Ada")));
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(alan)))
                .thenReturn(List.of(new OvertimeDecisionMailer.Recipient("alan@x.com", "Alan")));

        mailer.sendAll(new OvertimeDecided(null, UUID.randomUUID(), "REJECTED", null, List.of(
                new OvertimeDecided.Item(ada, LUNES, 60, null),
                new OvertimeDecided.Item(ada, LUNES.plusDays(1), 30, null),
                new OvertimeDecided.Item(alan, LUNES, 45, null))));

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(2)).send(sent.capture());
        assertThat(sent.getAllValues()).extracting(m -> {
            try {
                return m.getSubject();
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        }).containsOnly("Tu tiempo extra fue rechazado");
    }

    @Test
    void apagado_noEnviaNada() {
        OvertimeDecisionMailer off = new OvertimeDecisionMailer(mail, jdbc, new OvertimeMailProperties(false, "x", null));
        off.onDecided(new OvertimeDecided(null, null, "APPROVED", null, List.of()));
        verify(mail, never()).createMimeMessage();
    }
}
