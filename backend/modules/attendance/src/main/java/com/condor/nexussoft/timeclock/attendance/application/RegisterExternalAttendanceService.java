package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.EventTypeInference;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceEventType;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceRecord;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator.LastEvent;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceStatus;
import com.condor.nexussoft.timeclock.attendance.domain.BreakType;
import com.condor.nexussoft.timeclock.attendance.domain.BreakAllowancePolicy;
import com.condor.nexussoft.timeclock.attendance.domain.BreakTypePolicy;
import com.condor.nexussoft.timeclock.attendance.domain.EventTypeCatalog;
import com.condor.nexussoft.timeclock.attendance.domain.RejectionReason;
import com.condor.nexussoft.timeclock.attendance.domain.event.AttendanceRegistered;
import com.condor.nexussoft.timeclock.attendance.domain.event.AttendanceRejected;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.AttendanceResult;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.RegisterExternalAttendanceUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.*;
import com.condor.nexussoft.timeclock.shared.domain.AuthorizationException;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Marcación de un sistema externo en nombre de un colaborador (ADR-013). Es un camino aparte de
 * {@link RegisterAttendanceService} porque casi todo lo que aquel valida (QR, GPS, antifraude,
 * dispositivo, foto, biometría) prueba que la persona está presente, y eso aquí ya lo garantizó el
 * sistema emisor. Se conservan las reglas de la jornada: tipo de evento, horario y secuencia.
 *
 * <p>La hora oficial es la del evento, no la de llegada: es la excepción a RN-11 que recoge el ADR,
 * acotada en el pasado y en el futuro. La de llegada queda en {@code created_at} y en el evento de
 * dominio, igual que en un lote offline.</p>
 */
@Service
public class RegisterExternalAttendanceService implements RegisterExternalAttendanceUseCase {

    private static final String SOURCE = "EXTERNAL";
    private static final String EXTERNAL_FLAG = "EXTERNAL_SOURCE";

    /** Margen para relojes desfasados: un minuto de más en el emisor no debe perder la marca. */
    private static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);

    /** Centinela para un código de descanso que no existe: ningún id real coincide con él. */
    private static final UUID UNKNOWN_BREAK_TYPE = new UUID(0L, 0L);

    private final ExternalIntegrationPort integration;
    private final AttendanceRepositoryPort attendance;
    private final IdempotencyStorePort idempotency;
    private final WorkSitePolicyPort sitePolicy;
    private final SchedulePolicyPort schedulePolicy;
    private final EventTypeConfigPort eventTypeConfig;
    private final BreakTypePort breakTypes;
    private final BreakAllowancePort breakAllowance;
    private final CompanyPolicyPort companyPolicy;
    private final ContractPolicyPort contractPolicy;
    private final AttendanceEventPublisherPort events;
    private final LateArrivalGate lateGate;
    private final Clock clock;
    private final long maxAgeHours;

    public RegisterExternalAttendanceService(ExternalIntegrationPort integration, AttendanceRepositoryPort attendance,
                                             IdempotencyStorePort idempotency, WorkSitePolicyPort sitePolicy,
                                             SchedulePolicyPort schedulePolicy, EventTypeConfigPort eventTypeConfig,
                                             BreakTypePort breakTypes, BreakAllowancePort breakAllowance,
                                             CompanyPolicyPort companyPolicy,
                                             ContractPolicyPort contractPolicy, AttendanceEventPublisherPort events,
                                             LateArrivalGate lateGate, Clock clock,
                                             @Value("${attendance.offline.max-age-hours:72}") long maxAgeHours) {
        this.integration = integration;
        this.attendance = attendance;
        this.idempotency = idempotency;
        this.sitePolicy = sitePolicy;
        this.schedulePolicy = schedulePolicy;
        this.eventTypeConfig = eventTypeConfig;
        this.breakTypes = breakTypes;
        this.breakAllowance = breakAllowance;
        this.companyPolicy = companyPolicy;
        this.contractPolicy = contractPolicy;
        this.events = events;
        this.lateGate = lateGate;
        this.clock = clock;
        this.maxAgeHours = maxAgeHours;
    }

    @Override
    @Transactional
    public AttendanceResult register(UUID tenantId, UUID apiClientId, ExternalAttendanceCommand cmd) {
        // Antes que la idempotencia: una credencial revocada no debe obtener ni resultados previos.
        if (!integration.isClientActive(tenantId, apiClientId)) {
            throw new AuthorizationException("API_CLIENT_REVOKED", "La credencial ya no está activa.");
        }
        return registerTrusted(tenantId, cmd, "apiClientId", apiClientId, List.of(EXTERNAL_FLAG));
    }

    /** El controlador del reloj ya comprobó que está registrado, activo y en una IP permitida. */
    @Override
    @Transactional
    public AttendanceResult registerFromClock(UUID tenantId, UUID timeClockId, ExternalAttendanceCommand cmd) {
        return registerTrusted(tenantId, cmd, "timeClockId", timeClockId, List.of(EXTERNAL_FLAG, "TIME_CLOCK"));
    }

    private AttendanceResult registerTrusted(UUID tenantId, ExternalAttendanceCommand cmd, String issuerKey,
                                             UUID issuerId, List<String> baseFlags) {
        var previous = idempotency.find(tenantId, cmd.operationUuid());
        if (previous.isPresent()) {
            return previous.get();
        }

        // Lo que sigue impide crear el registro: sin colaborador, centro u hora válidos no hay marca
        // que guardar. Es un error del emisor (422), corregible y reintentable con el mismo UUID.
        UUID userId = eligibleCollaborator(tenantId, cmd.employeeCode());
        if (!sitePolicy.isActive(tenantId, cmd.workSiteId())) {
            throw new DomainException("WORK_SITE_NOT_FOUND", "El centro de trabajo no existe o no está activo.");
        }
        Instant now = clock.instant();
        requireInRange(cmd.eventTime(), now);

        UUID recordId = UUID.randomUUID();
        List<String> flags = new ArrayList<>(baseFlags);
        RejectionReason reason = null;

        // La tolerancia a futuro evita perder la marca de un reloj adelantado, pero la hora oficial no
        // puede pasar de la de llegada: una marca por QR posterior se validaría contra esta y quedaría
        // fechada antes que ella, desordenando la jornada.
        Instant eventTime = cmd.eventTime();
        if (eventTime.isAfter(now)) {
            eventTime = now;
            flags.add("EVENT_TIME_CLAMPED");
        }

        // Sin tipo (reloj en el que solo se pone el dedo): se deduce de la jornada.
        AttendanceEventType eventType;
        if (cmd.eventType() == null || cmd.eventType().isBlank()) {
            Instant since = eventTime.minus(companyPolicy.find(tenantId).openShiftMaxHours(), ChronoUnit.HOURS);
            eventType = EventTypeInference.infer(attendance.findLastAcceptedEventBefore(tenantId, userId, since, eventTime));
            flags.add("EVENT_TYPE_INFERRED");
        } else {
            eventType = AttendanceEventType.valueOf(cmd.eventType());
        }

        if (EventTypeCatalog.isConfigurable(eventType)
                && !EventTypeCatalog.isEnabled(eventType, eventTypeConfig.findByTenant(tenantId))) {
            reason = RejectionReason.EVENT_TYPE_DISABLED;
        }

        // Categoría del descanso por código (V30). Opcional aquí: el sistema emisor puede no conocer
        // las categorías de la empresa; si manda una, debe existir y estar habilitada.
        UUID breakTypeId = null;
        if (reason == null && eventType == AttendanceEventType.INICIO_DESCANSO) {
            BreakTypePolicy.Resolution breakType = resolveBreakTypeCode(tenantId, cmd.breakTypeCode());
            breakTypeId = breakType.breakTypeId();
            reason = breakType.rejection();
        }

        // Mismo criterio que el registro normal: la ventana solo rechaza la ENTRADA (RN-15), y sin
        // turno vigente se acepta con NO_SCHEDULE.
        SchedulePolicyPort.ScheduleDecision schedule =
                schedulePolicy.check(tenantId, userId, cmd.workSiteId(), eventType, eventTime);
        // Una SALIDA tras la ventana de quien genera extra (V43) no se marca: es tiempo extra.
        boolean outOfWindow = schedule.flaggedOutOfWindow();
        boolean noSchedule = schedule.outcome() == SchedulePolicyPort.Outcome.NO_SCHEDULE;
        if (outOfWindow) {
            flags.add("OUT_OF_SCHEDULE");
        }
        if (noSchedule) {
            flags.add("NO_SCHEDULE");
        }
        if (reason == null && outOfWindow && eventType == AttendanceEventType.ENTRADA) {
            reason = RejectionReason.OUT_OF_SCHEDULE;
        }

        // Contrato (RN-66/67), igual que el registro normal: se atribuye el proyecto y, fuera de
        // vigencia, la marca se acepta marcada.
        ContractPolicyPort.ContractDecision contract =
                contractPolicy.check(tenantId, userId, cmd.workSiteId(), eventTime);
        if (contract.outOfValidity()) {
            flags.add("OUT_OF_CONTRACT");
        }

        Optional<LastEvent> last = Optional.empty();
        if (reason == null) {
            SequenceCheck sequence = validateSequence(tenantId, userId, cmd.workSiteId(), eventType, eventTime);
            reason = sequence.rejection();
            last = sequence.last();
            if (eventType == AttendanceEventType.FIN_DESCANSO) {
                breakTypeId = BreakTypePolicy.resolve(eventType, null, List.of(), sequence.last(), false)
                        .breakTypeId();
            }
            // Límites de descanso (V38), con la hora del evento: solo si el emisor mandó categoría.
            if (reason == null && eventType == AttendanceEventType.INICIO_DESCANSO && breakTypeId != null) {
                Instant since = eventTime.minus(companyPolicy.find(tenantId).openShiftMaxHours(), ChronoUnit.HOURS);
                reason = BreakAllowancePolicy.check(breakTypeId,
                        breakAllowance.find(tenantId, userId, since, eventTime)).orElse(null);
            }
        }

        int lateMinutes = 0;
        if (reason == null && eventType == AttendanceEventType.ENTRADA
                && schedule.outcome() == SchedulePolicyPort.Outcome.WITHIN_WINDOW && schedule.minutesLate() > 0) {
            lateMinutes = schedule.minutesLate();
            flags.add("LATE");
        }

        // Retardo según el modo de la empresa (V47, V50): esperar al supervisor, rechazar o dejar pasar.
        LateArrivalGate.Outcome lateOutcome = reason == null && lateMinutes > 0
                ? lateGate.decide(tenantId, userId, cmd.workSiteId(), eventTime, last, schedule.shiftId(), lateMinutes)
                : LateArrivalGate.Outcome.ACCEPT;
        if (lateOutcome == LateArrivalGate.Outcome.REJECT_NOT_ALLOWED) {
            reason = RejectionReason.LATE_NOT_ALLOWED;
        } else if (lateOutcome == LateArrivalGate.Outcome.REJECT_DAY_BLOCKED) {
            reason = RejectionReason.LATE_DAY_BLOCKED;
        }
        boolean pendingApproval = lateOutcome == LateArrivalGate.Outcome.PENDING;
        if (pendingApproval) {
            flags.add("LATE_PENDING_APPROVAL");
        }
        AttendanceStatus status = reason != null ? AttendanceStatus.REJECTED
                : pendingApproval ? AttendanceStatus.PENDING_REVIEW : AttendanceStatus.ACCEPTED;
        AttendanceRecord record = new AttendanceRecord(recordId, tenantId, eventTime, userId, cmd.workSiteId(),
                schedule.shiftId(), eventType, status, reason, null, null, null, null, null, null,
                cmd.operationUuid(), SOURCE, false, null,
                validationsJson(flags, reason, lateMinutes, issuerKey, issuerId), breakTypeId, contract.projectId());
        attendance.save(record);

        AttendanceResult result = new AttendanceResult(recordId, status.name(),
                reason == null ? null : reason.name(), eventTime, null, flags, lateMinutes);
        idempotency.save(tenantId, cmd.operationUuid(), result);

        if (reason == null) {
            events.publish(AttendanceRegistered.of(tenantId, recordId, userId, cmd.workSiteId(),
                    eventType.name(), lateMinutes, outOfWindow, noSchedule, contract.projectId(),
                    contract.outOfValidity(), pendingApproval, now));
        } else {
            events.publish(AttendanceRejected.of(tenantId, recordId, userId, reason.name(), now));
        }
        return result;
    }

    private UUID eligibleCollaborator(UUID tenantId, String employeeCode) {
        ExternalIntegrationPort.Collaborator collaborator = integration.findCollaborator(tenantId, employeeCode)
                .orElseThrow(() -> new DomainException("EMPLOYEE_NOT_FOUND",
                        "No hay ningún colaborador con ese código de empleado."));
        switch (collaborator.eligibility()) {
            case INACTIVE -> throw new DomainException("EMPLOYEE_INACTIVE", "El colaborador no está activo.");
            case NOT_ENABLED -> throw new DomainException("EMPLOYEE_NOT_ENABLED",
                    "El usuario no está habilitado para registrar asistencia.");
            case ELIGIBLE -> { }
        }
        return collaborator.userId();
    }

    private void requireInRange(Instant eventTime, Instant now) {
        boolean tooOld = eventTime.isBefore(now.minus(maxAgeHours, ChronoUnit.HOURS));
        boolean inFuture = eventTime.isAfter(now.plus(FUTURE_TOLERANCE));
        if (tooOld || inFuture) {
            throw new DomainException("EVENT_TIME_OUT_OF_RANGE",
                    "La hora del evento no puede tener más de " + maxAgeHours + " horas ni estar en el futuro.");
        }
    }

    /**
     * La jornada se evalúa en el momento del evento, no en el de llegada. Una marca anterior a otra
     * ya aceptada se rechaza en vez de intercalarse, porque podría invalidar lo que ya se dio por
     * bueno: de ahí que el emisor deba enviar en orden cronológico por colaborador.
     */
    private SequenceCheck validateSequence(UUID tenantId, UUID userId, UUID workSiteId,
                                           AttendanceEventType eventType, Instant eventTime) {
        if (attendance.existsAcceptedEventSince(tenantId, userId, eventTime)) {
            return new SequenceCheck(RejectionReason.INVALID_SEQUENCE, Optional.empty());
        }
        Instant since = eventTime.minus(companyPolicy.find(tenantId).openShiftMaxHours(), ChronoUnit.HOURS);
        Optional<LastEvent> last = attendance.findLastAcceptedEventBefore(tenantId, userId, since, eventTime);
        return new SequenceCheck(
                AttendanceSequenceValidator.validate(last, eventType, workSiteId).orElse(null), last);
    }

    /** Resultado de la secuencia y el estado de la jornada en el que se evaluó (FIN_DESCANSO hereda de él). */
    private record SequenceCheck(RejectionReason rejection, Optional<LastEvent> last) {
    }

    private BreakTypePolicy.Resolution resolveBreakTypeCode(UUID tenantId, String code) {
        List<BreakType> tenantTypes = breakTypes.findByTenant(tenantId);
        if (code == null || code.isBlank()) {
            return BreakTypePolicy.resolve(AttendanceEventType.INICIO_DESCANSO, null, tenantTypes,
                    Optional.empty(), false);
        }
        // Un código desconocido se traduce a un id que no casa con ninguna categoría → rechazo.
        UUID requested = tenantTypes.stream()
                .filter(t -> t.code().equalsIgnoreCase(code.trim()))
                .map(BreakType::id)
                .findFirst()
                .orElse(UNKNOWN_BREAK_TYPE);
        return BreakTypePolicy.resolve(AttendanceEventType.INICIO_DESCANSO, requested, tenantTypes,
                Optional.empty(), false);
    }

    private String validationsJson(List<String> flags, RejectionReason reason, int lateMinutes, String issuerKey,
                                   UUID issuerId) {
        String flagsArray = flags.stream().map(f -> "\"" + f + "\"").collect(Collectors.joining(",", "[", "]"));
        String reasonJson = reason == null ? "null" : "\"" + reason.name() + "\"";
        return "{\"flags\":" + flagsArray + ",\"rejectionReason\":" + reasonJson
                + ",\"lateMinutes\":" + lateMinutes + ",\"" + issuerKey + "\":\"" + issuerId + "\"}";
    }
}
