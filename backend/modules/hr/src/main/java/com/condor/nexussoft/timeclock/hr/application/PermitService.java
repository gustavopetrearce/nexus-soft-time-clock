package com.condor.nexussoft.timeclock.hr.application;

import com.condor.nexussoft.timeclock.hr.domain.event.HrRequestEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.condor.nexussoft.timeclock.hr.domain.DayCounter;
import com.condor.nexussoft.timeclock.hr.domain.PagedResult;
import com.condor.nexussoft.timeclock.hr.domain.PayStatus;
import com.condor.nexussoft.timeclock.hr.domain.Permit;
import com.condor.nexussoft.timeclock.hr.domain.PermitFilter;
import com.condor.nexussoft.timeclock.hr.domain.PermitReason;
import com.condor.nexussoft.timeclock.hr.domain.PermitStatus;
import com.condor.nexussoft.timeclock.hr.domain.PermitType;
import com.condor.nexussoft.timeclock.hr.domain.VacationPolicy;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase;
import com.condor.nexussoft.timeclock.hr.domain.port.out.DepartmentScopePort;
import com.condor.nexussoft.timeclock.hr.domain.port.out.PermitRepositoryPort;
import com.condor.nexussoft.timeclock.hr.domain.port.out.VacationPolicyRepositoryPort;
import com.condor.nexussoft.timeclock.shared.domain.AuthorizationException;
import com.condor.nexussoft.timeclock.shared.domain.UserNotice;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Permisos de colaboradores. Reglas:
 * <ul>
 *   <li>El colaborador SOLICITA sus permisos (entrada tarde, salida temprano, falta) desde la app,
 *       como las vacaciones, con observaciones obligatorias; nace PENDIENTE y quien tiene
 *       {@code permit:manage} lo aprueba o rechaza (V40). No puede solicitar incapacidades.</li>
 *   <li>El personal solo REGISTRA incapacidades (falta con motivo INCAPACIDAD), que nacen APROBADAS.
 *       Solo lo APROBADO cuenta en asistencia, traslapes y goce.</li>
 *   <li>Entrada tarde / salida temprano: un solo día y con la hora autorizada. Falta: rango de días.</li>
 *   <li>Sin traslape con otro permiso aprobado del mismo tipo.</li>
 *   <li>Los días de una falta se cuentan como en vacaciones (naturales o hábiles según la política).</li>
 *   <li>El goce de sueldo solo lo fija quien tiene {@code permit:pay} (RR. HH.), en el alta o después
 *       sobre un permiso que aprobó otra persona; puede re-decidirse mientras siga aprobado.</li>
 *   <li>La cancelación es definitiva.</li>
 * </ul>
 */
@Service
public class PermitService implements PermitUseCase {

    /** Tope de filas de un reporte que se exporta en el cliente. */
    static final int REPORT_LIMIT = 5000;

    private final PermitRepositoryPort permits;
    private final VacationPolicyRepositoryPort policies;
    private final DepartmentScopePort scope;
    private final ApplicationEventPublisher events;

    public PermitService(PermitRepositoryPort permits, VacationPolicyRepositoryPort policies, DepartmentScopePort scope,
                         ApplicationEventPublisher events) {
        this.permits = permits;
        this.policies = policies;
        this.scope = scope;
        this.events = events;
    }


    private Permit announce(Permit p, String action, UUID actor, String note) {
        events.publishEvent(new HrRequestEvent(p.tenantId(), "PERMIT", action, p.id(), p.userId(), actor,
                p.startDate(), p.endDate(), p.days(), p.type().name() + "/" + p.reason().name(), p.timeAt(), note));
        return p;
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResult<Permit> search(UUID tenantId, UUID actorId, PermitFilter filter, int page, int size) {
        return permits.search(tenantId, filter == null ? PermitFilter.none() : filter,
                scope.listScope(tenantId, actorId), page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Permit> report(UUID tenantId, UUID actorId, PermitFilter filter) {
        return permits.findAll(tenantId, filter == null ? PermitFilter.none() : filter,
                scope.listScope(tenantId, actorId), REPORT_LIMIT);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Permit> listForUser(UUID tenantId, UUID userId) {
        return permits.findByUser(tenantId, userId);
    }

    @Override
    @Transactional
    public Permit create(CreateCommand c) {
        if (c.type() == null || c.reason() == null) {
            throw new IllegalArgumentException("El tipo y el motivo del permiso son obligatorios.");
        }
        if (!isIncapacity(c.type(), c.reason())) {
            throw new IllegalArgumentException(
                    "El personal solo registra incapacidades; los demás permisos los solicita el colaborador.");
        }
        if (c.payStatus() != null && !c.canDecidePay()) {
            throw new AuthorizationException("PERMIT_PAY_FORBIDDEN",
                    "Solo RR. HH. puede decidir el goce de sueldo de un permiso.");
        }
        if (c.payStatus() == PayStatus.PENDING_REVIEW) {
            throw new IllegalArgumentException("El goce de sueldo debe ser WITH_PAY o WITHOUT_PAY.");
        }
        if (c.userId() == null || !permits.isCollaborator(c.tenantId(), c.userId())) {
            throw new NoSuchElementException("Colaborador no encontrado.");
        }
        requireScope(c.tenantId(), c.grantedBy(), c.userId());
        LocalDate start = c.startDate();
        LocalDate end = validPeriod(c.type(), start, c.endDate(), c.timeAt());
        if (permits.overlaps(c.tenantId(), c.userId(), c.type(), start, end)) {
            throw new IllegalStateException("El colaborador ya tiene un permiso de este tipo que se traslapa con el periodo.");
        }
        int days = countDays(c.tenantId(), c.type(), start, end);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        boolean payDecided = c.payStatus() != null;
        Permit permit = new Permit(
                UUID.randomUUID(), c.tenantId(), c.userId(), c.type(), c.reason(), trimToNull(c.notes()),
                start, end, days, null,
                PermitStatus.APPROVED, c.grantedBy(), null, null, null,
                payDecided ? c.payStatus() : PayStatus.PENDING_REVIEW,
                payDecided ? c.grantedBy() : null, payDecided ? now : null, null,
                null, null, null, null, now);
        Permit saved = permits.save(permit);
        events.publishEvent(new UserNotice(saved.tenantId(), saved.userId(), "INCAPACITY_REGISTERED",
                "Incapacidad registrada", "RR. HH. registró tu incapacidad "
                        + UserNotice.period(saved.startDate(), saved.endDate()) + "."));
        return saved;
    }

    @Override
    @Transactional
    public Permit request(RequestCommand c) {
        if (c.type() == null || c.reason() == null) {
            throw new IllegalArgumentException("El tipo y el motivo del permiso son obligatorios.");
        }
        if (c.reason() == PermitReason.INCAPACIDAD) {
            throw new IllegalArgumentException("Las incapacidades las registra RR. HH.; no se solicitan desde la app.");
        }
        String notes = trimToNull(c.notes());
        if (notes == null) {
            throw new IllegalArgumentException("Describe en observaciones el motivo del permiso.");
        }
        if (notes.length() > 500) {
            throw new IllegalArgumentException("Las observaciones no pueden exceder 500 caracteres.");
        }
        if (c.userId() == null || !permits.isCollaborator(c.tenantId(), c.userId())) {
            throw new NoSuchElementException("Colaborador no encontrado.");
        }
        LocalDate start = c.startDate();
        LocalDate end = validPeriod(c.type(), start, c.endDate(), c.timeAt());
        if (permits.overlapsApprovedOrPending(c.tenantId(), c.userId(), c.type(), start, end)) {
            throw new IllegalStateException("Ya tienes un permiso o solicitud de este tipo que se traslapa con el periodo.");
        }
        int days = countDays(c.tenantId(), c.type(), start, end);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Permit saved = permits.save(new Permit(
                UUID.randomUUID(), c.tenantId(), c.userId(), c.type(), c.reason(), notes,
                start, end, days, c.type() == PermitType.ABSENCE ? null : c.timeAt(),
                PermitStatus.PENDING, null, null, null, null,
                PayStatus.PENDING_REVIEW, null, null, null,
                c.userId(), null, null, null, now));
        return announce(saved, "REQUESTED", c.userId(), notes);
    }

    private static boolean isIncapacity(PermitType type, PermitReason reason) {
        return type == PermitType.ABSENCE && reason == PermitReason.INCAPACIDAD;
    }

    /**
     * Valida fechas y hora según el tipo y devuelve la fecha fin efectiva. Entrada tarde / salida
     * temprano: un solo día y con hora. Falta: rango de días, sin hora.
     */
    private static LocalDate validPeriod(PermitType type, LocalDate start, LocalDate endDate, LocalTime timeAt) {
        boolean absence = type == PermitType.ABSENCE;
        LocalDate end = absence ? (endDate == null ? start : endDate) : start;
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("El periodo es inválido: la fecha fin no puede ser anterior al inicio.");
        }
        if (absence && timeAt != null) {
            throw new IllegalArgumentException("Un permiso de falta no lleva hora.");
        }
        if (!absence && timeAt == null) {
            throw new IllegalArgumentException(type == PermitType.LATE_ARRIVAL
                    ? "Indica la hora autorizada de llegada."
                    : "Indica la hora autorizada de salida.");
        }
        return end;
    }

    /** Un permiso de un día (entrada/salida) cuenta 1 aunque caiga en fin de semana: es un día concreto. */
    private int countDays(UUID tenantId, PermitType type, LocalDate start, LocalDate end) {
        int days = 1;
        if (type == PermitType.ABSENCE) {
            VacationPolicy policy = policies.findByTenant(tenantId).orElseGet(() -> VacationPolicy.defaults(tenantId));
            days = DayCounter.count(start, end, policy.countBusinessDaysOnly());
        }
        if (days <= 0) {
            throw new IllegalArgumentException("El periodo no contiene días válidos.");
        }
        return days;
    }

    @Override
    @Transactional
    public Permit resolve(ResolveCommand c) {
        Permit p = load(c.tenantId(), c.permitId());
        requireScope(c.tenantId(), c.resolvedBy(), p.userId());
        if (p.status() != PermitStatus.PENDING) {
            throw new IllegalStateException("La solicitud ya fue resuelta.");
        }
        if (c.approve() && permits.overlaps(c.tenantId(), p.userId(), p.type(), p.startDate(), p.endDate())) {
            throw new IllegalStateException("El colaborador ya tiene un permiso aprobado que se traslapa con el periodo.");
        }
        Permit saved = permits.save(p.resolve(c.approve(), c.resolvedBy(), trimToNull(c.note()),
                OffsetDateTime.now(ZoneOffset.UTC)));
        events.publishEvent(new UserNotice(saved.tenantId(), saved.userId(),
                c.approve() ? "PERMIT_APPROVED" : "PERMIT_REJECTED",
                c.approve() ? "Permiso aprobado" : "Permiso rechazado",
                UserNotice.withNote("Tu permiso " + UserNotice.period(saved.startDate(), saved.endDate())
                        + (c.approve() ? " fue aprobado." : " fue rechazado."), c.note())));
        return saved;
    }

    @Override
    @Transactional
    public Permit cancel(CancelCommand c) {
        Permit p = load(c.tenantId(), c.permitId());
        requireScope(c.tenantId(), c.cancelledBy(), p.userId());
        if (p.status() != PermitStatus.APPROVED) {
            throw new IllegalStateException(p.status() == PermitStatus.CANCELLED
                    ? "El permiso ya fue cancelado."
                    : "Solo se cancela un permiso aprobado.");
        }
        return permits.save(p.cancel(c.cancelledBy(), trimToNull(c.note()), OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @Override
    @Transactional
    public Permit decidePay(DecidePayCommand c) {
        if (c.payStatus() == null || c.payStatus() == PayStatus.PENDING_REVIEW) {
            throw new IllegalArgumentException("El goce de sueldo debe ser WITH_PAY o WITHOUT_PAY.");
        }
        Permit p = load(c.tenantId(), c.permitId());
        requireNotSelf(c.decidedBy(), p.userId());
        if (p.status() != PermitStatus.APPROVED) {
            throw new IllegalStateException("Solo se decide el goce de un permiso aprobado.");
        }
        return permits.save(p.decidePay(c.payStatus(), c.decidedBy(), trimToNull(c.note()),
                OffsetDateTime.now(ZoneOffset.UTC)));
    }

    /** Solo un supervisor del departamento del colaborador (o quien no tiene recorte) gestiona sus permisos. */
    private void requireScope(UUID tenantId, UUID actorId, UUID employeeId) {
        requireNotSelf(actorId, employeeId);
        if (!scope.covers(tenantId, actorId, employeeId)) {
            throw new AuthorizationException("DEPARTMENT_SCOPE",
                    "Solo un supervisor del departamento del colaborador, administración o RR. HH. pueden gestionar sus permisos.");
        }
    }

    /** Nadie, ni RR. HH., decide lo suyo: lo ve otra persona con permiso. */
    private static void requireNotSelf(UUID actorId, UUID employeeId) {
        if (employeeId.equals(actorId)) {
            throw new AuthorizationException("SELF_DECISION", "No puedes decidir sobre tus propias solicitudes.");
        }
    }

    private Permit load(UUID tenantId, UUID id) {
        return permits.find(tenantId, id).orElseThrow(() -> new NoSuchElementException("Permiso no encontrado."));
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
