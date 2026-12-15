package com.condor.nexussoft.timeclock.notifications.infrastructure.web;

import com.condor.nexussoft.timeclock.notifications.domain.Notification;
import com.condor.nexussoft.timeclock.notifications.domain.port.in.NotificationUseCase;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import com.condor.nexussoft.timeclock.platform.web.PageResponse;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/** Notificaciones del usuario autenticado (RF-27). */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationUseCase notifications;

    public NotificationController(NotificationUseCase notifications) {
        this.notifications = notifications;
    }

    public record NotificationResponse(UUID id, String channel, String type, String title, String body,
                                       String status, boolean read, String link, Instant createdAt) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.id(), n.channel().name(), n.type(), n.title(), n.body(),
                    n.status().name(), n.read(), n.link(), n.createdAt());
        }
    }

    private static UUID me() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public PageResponse<NotificationResponse> myNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Paged<Notification> result = notifications.list(TenantContext.require(), me(), page, size);
        return PageResponse.of(result.items().stream().map(NotificationResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    public record UnreadCount(long count) {
    }

    /** Para la cifra de la campana (web y móvil). */
    @GetMapping("/me/unread-count")
    @PreAuthorize("isAuthenticated()")
    public UnreadCount unreadCount() {
        return new UnreadCount(notifications.unreadCount(TenantContext.require(), me()));
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> markRead(@PathVariable UUID id) {
        return notifications.markRead(TenantContext.require(), me(), id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    /** Marca como leídas todas las del usuario (al abrir la bandeja en el móvil, o «Marcar todas»). */
    @PostMapping("/me/read")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead() {
        notifications.markAllRead(TenantContext.require(), me());
    }
}
