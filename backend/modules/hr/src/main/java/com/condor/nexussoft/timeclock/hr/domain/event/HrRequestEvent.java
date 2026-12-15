package com.condor.nexussoft.timeclock.hr.domain.event;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Una solicitud de RR. HH. (permiso o vacaciones) que cambió de estado: la pidió el colaborador o
 * alguien la resolvió. Lo consume el módulo de notificaciones, tras confirmarse la transacción.
 *
 * @param kind     {@code PERMIT} o {@code VACATION}.
 * @param action   {@code REQUESTED}, {@code APPROVED}, {@code REJECTED}, {@code CANCELLATION_REQUESTED},
 *                 {@code CANCELLATION_ACCEPTED} o {@code CANCELLATION_REJECTED}.
 * @param userId   colaborador dueño de la solicitud.
 * @param actorId  quien hizo el cambio (el colaborador al pedir; el aprobador al resolver).
 * @param detail   tipo y motivo del permiso ({@code LATE_ARRIVAL/FAMILIAR}); nulo en vacaciones.
 * @param timeAt   hora autorizada de un permiso de entrada tarde o salida temprano; si no, nulo.
 * @param note     nota del aprobador o motivo de la cancelación; puede ser nulo.
 */
public record HrRequestEvent(UUID tenantId, String kind, String action, UUID requestId, UUID userId, UUID actorId,
                             LocalDate startDate, LocalDate endDate, int days, String detail, LocalTime timeAt,
                             String note) {
}
