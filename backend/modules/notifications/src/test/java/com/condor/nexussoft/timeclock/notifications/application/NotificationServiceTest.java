package com.condor.nexussoft.timeclock.notifications.application;

import com.condor.nexussoft.timeclock.hr.domain.event.HrRequestEvent;
import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.NotificationRepositoryPort;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.PushSenderPort;
import com.condor.nexussoft.timeclock.notifications.domain.port.out.RecipientDirectoryPort;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import com.condor.nexussoft.timeclock.shared.domain.UserNotice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationServiceTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 8, 24);

    @Mock NotificationRepositoryPort notifications;
    @Mock PushSenderPort push;
    @Mock RecipientDirectoryPort directory;

    private NotificationService service;
    private final UUID tenant = UUID.randomUUID();
    private final UUID ada = UUID.randomUUID();
    private final UUID grace = UUID.randomUUID();
    private final UUID alan = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, push, directory);
        when(push.send(any(), any(), any())).thenReturn(true);
        when(directory.displayName(tenant, ada)).thenReturn(Optional.of("Ada Lovelace"));
    }

    private List<Notification> saved(int times) {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notifications, times(times)).save(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void registroRechazado_avisaAlColaboradorConElMotivoLegible() {
        service.onAttendanceRejected(tenant, UUID.randomUUID(), ada, "OUT_OF_GEOFENCE");

        Notification n = saved(1).get(0);
        assertThat(n.userId()).isEqualTo(ada);
        assertThat(n.status()).isEqualTo(Notification.Status.SENT);
        assertThat(n.body()).contains("fuera de la geocerca");
        verify(directory, never()).holdersOf(any(), any(), any(), any());
    }

    @Test
    void registroSospechoso_avisaALosSupervisoresDelCentroUnaVez() {
        UUID record = UUID.randomUUID();
        UUID site = UUID.randomUUID();
        when(directory.workSiteOfRecord(tenant, record)).thenReturn(Optional.of(site));
        when(directory.holdersOf(tenant, "attendance:read", site, ada)).thenReturn(List.of(grace, alan));
        when(notifications.existsSince(eq(tenant), eq(alan), eq("ATTENDANCE_SUSPICIOUS"), eq(ada.toString()), any()))
                .thenReturn(true);

        service.onAttendanceRejected(tenant, record, ada, "FRAUD_MOCK_LOCATION");

        List<Notification> all = saved(2);
        assertThat(all.get(1).userId()).isEqualTo(grace);
        assertThat(all.get(1).body()).contains("Ada Lovelace", "ubicación simulada");
        assertThat(all.get(1).link()).isEqualTo("/attendance-events");
    }

    @Test
    void solicitudDePermiso_avisaAQuienLaAprueba() {
        when(directory.holdersOf(tenant, "permit:manage", null, ada)).thenReturn(List.of(grace));

        service.onHrRequest(new HrRequestEvent(tenant, "PERMIT", "REQUESTED", UUID.randomUUID(), ada, ada,
                LUNES, LUNES, 1, "LATE_ARRIVAL/FAMILIAR", LocalTime.of(10, 0), "Junta escolar"));

        Notification n = saved(1).get(0);
        assertThat(n.userId()).isEqualTo(grace);
        assertThat(n.type()).isEqualTo("PERMIT_REQUESTED");
        assertThat(n.body()).isEqualTo("Ada Lovelace solicita entrada tarde por asunto familiar · 24/08/2026 a las 10:00.");
        assertThat(n.link()).isEqualTo("/permits");
    }

    @Test
    void decisionesDelColaborador_lleganPorUserNotice_ySinDuplicado() {
        // La resolución de hr ya no genera aviso aquí: lo da el UserNotice de la misma decisión.
        service.onHrRequest(new HrRequestEvent(tenant, "VACATION", "APPROVED", UUID.randomUUID(), ada, grace,
                LUNES, LUNES.plusDays(4), 5, null, null, "Disfrútalas"));
        verify(notifications, never()).save(any());

        service.record(new UserNotice(tenant, ada, "VACATION_APPROVED", "Vacaciones aprobadas",
                "Tus vacaciones del 24/08/2026 al 28/08/2026 fueron aprobadas. Nota: Disfrútalas"));
        Notification n = saved(1).get(0);
        assertThat(n.userId()).isEqualTo(ada);
        assertThat(n.channel()).isEqualTo(Notification.Channel.INAPP);
        assertThat(n.status()).isEqualTo(Notification.Status.SENT);
        assertThat(n.createdAt()).isNotNull();
    }

    @Test
    void tiempoExtraDecidido_unAvisoPorColaborador() {
        service.onOvertimeDecided(new OvertimeDecided(tenant, grace, "APPROVED", null, List.of(
                new OvertimeDecided.Item(ada, LUNES.plusDays(1), 90, 60),
                new OvertimeDecided.Item(ada, LUNES, 60, 60),
                new OvertimeDecided.Item(alan, LUNES, 45, 45))));

        List<Notification> all = saved(2);
        assertThat(all.get(0).userId()).isEqualTo(ada);
        assertThat(all.get(0).body()).isEqualTo("24/08/2026 (1 h); 25/08/2026 (1 h de 1 h 30 min).");
        assertThat(all.get(1).userId()).isEqualTo(alan);
    }

    @Test
    void textos() {
        assertThat(NotificationService.permitText("ABSENCE/MEDICO")).isEqualTo("Falta por cita médica");
        assertThat(NotificationService.minutes(45)).isEqualTo("45 min");
        assertThat(NotificationService.reasonText("SOMETHING_NEW")).isEqualTo("SOMETHING_NEW");
        verify(directory, never()).holdersOf(any(), any(), isNull(), any());
    }
}
