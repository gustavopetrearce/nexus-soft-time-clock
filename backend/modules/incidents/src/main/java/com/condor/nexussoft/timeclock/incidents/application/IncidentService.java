package com.condor.nexussoft.timeclock.incidents.application;

import com.condor.nexussoft.timeclock.attendance.domain.port.in.LateArrivalDecisionUseCase;
import com.condor.nexussoft.timeclock.incidents.domain.Incident;
import com.condor.nexussoft.timeclock.incidents.domain.port.in.IncidentManagementUseCase;
import com.condor.nexussoft.timeclock.incidents.domain.port.out.IncidentRepositoryPort;
import com.condor.nexussoft.timeclock.incidents.domain.port.out.IncidentScopePort;
import com.condor.nexussoft.timeclock.shared.domain.AuthorizationException;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import com.condor.nexussoft.timeclock.shared.domain.UserNotice;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IncidentService implements IncidentManagementUseCase {

    private final IncidentRepositoryPort incidents;
    private final IncidentScopePort scope;
    private final LateArrivalDecisionUseCase lateArrivals;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public IncidentService(IncidentRepositoryPort incidents, IncidentScopePort scope,
                           LateArrivalDecisionUseCase lateArrivals, ApplicationEventPublisher events, Clock clock) {
        this.incidents = incidents;
        this.scope = scope;
        this.lateArrivals = lateArrivals;
        this.events = events;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Paged<Incident> list(UUID tenantId, UUID actorId, String status, int page, int size) {
        return incidents.findByTenant(tenantId, status, scope.listScope(tenantId, actorId), page, size);
    }

    @Override
    @Transactional
    public Incident resolve(UUID tenantId, UUID incidentId, String status, String note, UUID resolverId) {
        Incident incident = incidents.findByIdAndTenant(incidentId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Incidencia", incidentId));
        if (!scope.covers(tenantId, resolverId, incident.userId())) {
            throw new AuthorizationException("DEPARTMENT_SCOPE",
                    "Solo un supervisor del departamento del colaborador, administración o RR. HH. pueden resolver esta incidencia.");
        }
        Incident.Status newStatus = Incident.Status.valueOf(status);
        incident.resolve(newStatus, note, resolverId, clock.instant());
        if (incident.type() == Incident.Type.RETARDO && incident.relatedAttendanceId() != null) {
            decideLateEntry(tenantId, incident.relatedAttendanceId(), newStatus);
        }
        if (incident.type() == Incident.Type.RETARDO
                && (newStatus == Incident.Status.APPROVED || newStatus == Incident.Status.REJECTED)) {
            boolean ok = newStatus == Incident.Status.APPROVED;
            events.publishEvent(new UserNotice(tenantId, incident.userId(), ok ? "LATE_APPROVED" : "LATE_REJECTED",
                    ok ? "Retardo aprobado" : "Retardo rechazado",
                    UserNotice.withNote("Tu entrada con retardo " + UserNotice.period(incident.incidentDate(), null)
                            + (ok ? " fue aprobada: ya cuenta como asistencia." : " fue rechazada: no cuenta como asistencia."),
                            note)));
        }
        return incidents.update(incident);
    }

    /**
     * La ENTRADA con retardo sigue la decisión del RETARDO (V47). Si ya no estaba pendiente (retardos
     * anteriores a V47, o una marca cancelada) no hay nada que decidir y la incidencia se cierra igual.
     */
    private void decideLateEntry(UUID tenantId, UUID attendanceId, Incident.Status decision) {
        if (decision == Incident.Status.APPROVED || decision == Incident.Status.REJECTED) {
            lateArrivals.decide(tenantId, attendanceId, decision == Incident.Status.APPROVED);
        } else if (lateArrivals.isPending(tenantId, attendanceId)) {
            throw new DomainException("LATE_DECISION_REQUIRED",
                    "Aprueba o rechaza el retardo: la jornada del colaborador está detenida hasta que se decida.");
        }
    }

    @Override
    @Transactional
    public Incident openForRejectedAttendance(UUID tenantId, UUID userId, UUID attendanceId, String reason) {
        return incidents.save(Incident.openForRejectedAttendance(tenantId, userId, attendanceId, reason));
    }

    @Override
    @Transactional
    public Incident openForLateArrival(UUID tenantId, UUID userId, UUID attendanceId, int minutesLate) {
        return incidents.save(Incident.openForLateArrival(tenantId, userId, attendanceId, minutesLate));
    }

    @Override
    @Transactional
    public Incident openForOutOfWindow(UUID tenantId, UUID userId, UUID attendanceId, String eventKind) {
        return incidents.save(Incident.openForOutOfWindow(tenantId, userId, attendanceId, eventKind));
    }

    @Override
    @Transactional
    public Incident openForNoSchedule(UUID tenantId, UUID userId, UUID attendanceId) {
        return incidents.save(Incident.openForNoSchedule(tenantId, userId, attendanceId));
    }

    @Override
    @Transactional
    public Incident openForOutOfContract(UUID tenantId, UUID userId, UUID attendanceId) {
        return incidents.save(Incident.openForOutOfContract(tenantId, userId, attendanceId));
    }

    @Override
    @Transactional
    public List<Incident> closeForCancelledAttendance(UUID tenantId, UUID attendanceId, String reason,
                                                      UUID cancelledBy) {
        Instant now = clock.instant();
        String note = "Marcación cancelada: " + reason;
        List<Incident> open = incidents.findOpenByRelatedAttendance(tenantId, attendanceId);
        open.forEach(incident -> {
            incident.resolve(Incident.Status.RESOLVED, note, cancelledBy, now);
            incidents.update(incident);
        });
        return open;
    }
}
