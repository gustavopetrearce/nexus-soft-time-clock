package com.condor.nexussoft.timeclock.notifications.domain.port.in;

import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import com.condor.nexussoft.timeclock.shared.domain.UserNotice;

import java.util.UUID;

/** Notificaciones (RF-27). */
public interface NotificationUseCase {

    /** Notifica a un usuario que su registro fue rechazado (consumido de un evento). */
    void notifyRejectedAttendance(UUID tenantId, UUID userId, String reason);

    /** Guarda en la bandeja del usuario un aviso de algo suyo que se decidió (consumido de un evento). */
    void record(UserNotice notice);

    Paged<Notification> list(UUID tenantId, UUID userId, int page, int size);

    long unreadCount(UUID tenantId, UUID userId);

    void markAllRead(UUID tenantId, UUID userId);
}
