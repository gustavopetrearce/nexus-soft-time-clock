package com.condor.nexussoft.timeclock.notifications.infrastructure.web;

import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.notifications.domain.port.in.NotificationUseCase;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import com.condor.nexussoft.timeclock.platform.web.PageResponse;
import com.condor.nexussoft.timeclock.shared.domain.Paged;

import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Notificaciones del usuario autenticado (RF-27). */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationUseCase notifications;

    public NotificationController(NotificationUseCase notifications) {
        this.notifications = notifications;
    }

    public record NotificationResponse(UUID id, String channel, String type, String title,
                                       String body, String status, Instant createdAt) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.id(), n.channel().name(), n.type(),
                    n.title(), n.body(), n.status().name(), n.createdAt());
        }
    }

    public record UnreadCount(long count) {
    }

    @GetMapping("/me/unread-count")
    @PreAuthorize("isAuthenticated()")
    public UnreadCount unreadCount() {
        return new UnreadCount(notifications.unreadCount(TenantContext.require(), currentUserId()));
    }

    /** Marca como leídas todas las del usuario (al abrir la bandeja). */
    @PostMapping("/me/read")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead() {
        notifications.markAllRead(TenantContext.require(), currentUserId());
    }

    private static UUID currentUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public PageResponse<NotificationResponse> myNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID userId = UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
        Paged<Notification> result = notifications.list(TenantContext.require(), userId, page, size);
        return PageResponse.of(result.items().stream().map(NotificationResponse::from).toList(),
                result.page(), result.size(), result.total());
    }
}
