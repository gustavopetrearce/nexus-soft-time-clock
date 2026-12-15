package com.condor.nexussoft.timeclock.notifications.domain.port.in;

import com.condor.nexussoft.timeclock.hr.domain.event.HrRequestEvent;
import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import com.condor.nexussoft.timeclock.shared.domain.UserNotice;

import java.util.UUID;

public interface NotificationUseCase {

    /** Aviso al colaborador cuyo registro fue rechazado (compatibilidad). */
    void notifyRejectedAttendance(UUID tenantId, UUID userId, String reason);

    /**
     * Guarda en la bandeja del colaborador un aviso de algo suyo que se decidió (permiso, vacaciones,
     * incapacidad, retardo). Se consume dentro de la transacción de la decisión.
     */
    void record(UserNotice notice);

    /** Registro rechazado: aviso al colaborador y, si parece fraude, a quien supervisa su centro. */
    void onAttendanceRejected(UUID tenantId, UUID attendanceId, UUID userId, String reason);

    /**
     * Solicitud de permiso o vacaciones pedida o cancelación pedida: aviso a quien aprueba. Las
     * decisiones le llegan al colaborador por {@link #record(UserNotice)}.
     */
    void onHrRequest(HrRequestEvent event);

    /** Tiempo extra aprobado o rechazado: aviso a cada colaborador. */
    void onOvertimeDecided(OvertimeDecided event);

    Paged<Notification> list(UUID tenantId, UUID userId, int page, int size);

    long unreadCount(UUID tenantId, UUID userId);

    boolean markRead(UUID tenantId, UUID userId, UUID id);

    int markAllRead(UUID tenantId, UUID userId);
}
