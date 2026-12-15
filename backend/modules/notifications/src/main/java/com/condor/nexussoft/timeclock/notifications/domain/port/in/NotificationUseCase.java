package com.condor.nexussoft.timeclock.notifications.domain.port.in;

import com.condor.nexussoft.timeclock.hr.domain.event.HrRequestEvent;
import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import com.condor.nexussoft.timeclock.shared.domain.Paged;

import java.util.UUID;

public interface NotificationUseCase {

    /** Aviso al colaborador cuyo registro fue rechazado (compatibilidad). */
    void notifyRejectedAttendance(UUID tenantId, UUID userId, String reason);

    /** Registro rechazado: aviso al colaborador y, si parece fraude, a quien supervisa su centro. */
    void onAttendanceRejected(UUID tenantId, UUID attendanceId, UUID userId, String reason);

    /** Solicitud de permiso o vacaciones pedida (aviso a quien aprueba) o resuelta (aviso al colaborador). */
    void onHrRequest(HrRequestEvent event);

    /** Tiempo extra aprobado o rechazado: aviso a cada colaborador. */
    void onOvertimeDecided(OvertimeDecided event);

    Paged<Notification> list(UUID tenantId, UUID userId, int page, int size);

    long unreadCount(UUID tenantId, UUID userId);

    boolean markRead(UUID tenantId, UUID userId, UUID id);

    int markAllRead(UUID tenantId, UUID userId);
}
