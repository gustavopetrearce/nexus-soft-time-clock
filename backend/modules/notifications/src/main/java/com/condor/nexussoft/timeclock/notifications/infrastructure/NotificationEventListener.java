package com.condor.nexussoft.timeclock.notifications.infrastructure;

import com.condor.nexussoft.timeclock.attendance.domain.event.AttendanceRejected;
import com.condor.nexussoft.timeclock.hr.domain.event.HrRequestEvent;
import com.condor.nexussoft.timeclock.notifications.domain.port.in.NotificationUseCase;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeDecided;
import com.condor.nexussoft.timeclock.shared.domain.UserNotice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Convierte eventos de otros módulos en avisos (RF-27). Un fallo al avisar se registra y no
 * afecta la operación que lo originó.
 */
@Component
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    private final NotificationUseCase notifications;

    public NotificationEventListener(NotificationUseCase notifications) {
        this.notifications = notifications;
    }

    /** En la misma transacción que la decisión: si esta se revierte, el aviso tampoco queda. */
    @EventListener
    public void onUserNotice(UserNotice notice) {
        notifications.record(notice);
    }

    /** Llega por el outbox (ADR-005), ya confirmado el registro. */
    @EventListener
    public void onAttendanceRejected(AttendanceRejected event) {
        notifications.onAttendanceRejected(event.tenantId(), event.attendanceId(), event.userId(), event.reason());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onHrRequest(HrRequestEvent event) {
        try {
            notifications.onHrRequest(event);
        } catch (RuntimeException e) {
            log.warn("No se pudo avisar la solicitud {} {}: {}", event.kind(), event.action(), e.getMessage());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOvertimeDecided(OvertimeDecided event) {
        try {
            notifications.onOvertimeDecided(event);
        } catch (RuntimeException e) {
            log.warn("No se pudo avisar la decisión de tiempo extra: {}", e.getMessage());
        }
    }
}
