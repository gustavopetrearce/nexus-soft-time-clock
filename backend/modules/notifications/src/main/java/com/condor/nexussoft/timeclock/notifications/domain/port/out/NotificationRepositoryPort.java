package com.condor.nexussoft.timeclock.notifications.domain.port.out;

import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.shared.domain.Paged;

import java.time.Instant;
import java.util.UUID;

public interface NotificationRepositoryPort {

    Notification save(Notification notification);

    Paged<Notification> findByUser(UUID tenantId, UUID userId, int page, int size);

    long countUnread(UUID tenantId, UUID userId);

    /** Marca como leída una notificación del usuario; {@code false} si no es suya o no existe. */
    boolean markRead(UUID tenantId, UUID userId, UUID id);

    int markAllRead(UUID tenantId, UUID userId);

    /** ¿Ya recibió el usuario un aviso de este tipo y referencia desde {@code since}? */
    boolean existsSince(UUID tenantId, UUID userId, String type, String ref, Instant since);
}
