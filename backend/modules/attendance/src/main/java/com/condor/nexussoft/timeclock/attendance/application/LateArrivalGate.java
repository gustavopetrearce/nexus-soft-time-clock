package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.port.out.AttendanceRepositoryPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.CompanyPolicyPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.LatePermitPort;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator.LastEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Qué pasa con una ENTRADA después de la tolerancia (V47, V50), según el modo de la empresa. Con un
 * permiso de entrada tarde aprobado para ese día entra normalmente, en cualquier modo. Lo comparten el
 * registro normal y el de sistemas externos.
 */
@Component
public class LateArrivalGate {

    /** Decisión sobre la ENTRADA con retardo. */
    public enum Outcome {
        /** Se acepta (queda como retardo). */
        ACCEPT,
        /** Queda PENDING_REVIEW hasta que el supervisor decida. */
        PENDING,
        /** Se rechaza: la empresa no admite retardos sin permiso. */
        REJECT_NOT_ALLOWED,
        /** Se rechaza: el supervisor ya rechazó hoy su retardo a este turno. */
        REJECT_DAY_BLOCKED
    }

    private final CompanyPolicyPort companyPolicy;
    private final LatePermitPort latePermits;
    private final AttendanceRepositoryPort attendance;

    public LateArrivalGate(CompanyPolicyPort companyPolicy, LatePermitPort latePermits,
                           AttendanceRepositoryPort attendance) {
        this.companyPolicy = companyPolicy;
        this.latePermits = latePermits;
        this.attendance = attendance;
    }

    /**
     * {@code last}: último evento de la jornada antes de esta ENTRADA. Volver a entrar al mismo turno
     * tras una SALIDA no es llegar tarde: ese retardo se mide contra el inicio del turno y saldría de
     * horas, así que no se detiene la jornada por él.
     */
    public Outcome decide(UUID tenantId, UUID userId, UUID workSiteId, Instant at,
                          Optional<LastEvent> last, UUID shiftId, int lateMinutes) {
        if (lateMinutes <= 0 || isReentry(last, shiftId, at, lateMinutes)
                || latePermits.hasApprovedLateArrival(tenantId, userId, workSiteId, at)) {
            return Outcome.ACCEPT;
        }
        return switch (companyPolicy.find(tenantId).lateArrivalMode()) {
            case ALLOW -> Outcome.ACCEPT;
            case BLOCK -> Outcome.REJECT_NOT_ALLOWED;
            case APPROVAL -> shiftId != null
                    && attendance.hasRejectedLateEntry(tenantId, userId, shiftId, today(at, lateMinutes))
                    ? Outcome.REJECT_DAY_BLOCKED : Outcome.PENDING;
        };
    }

    /** Desde una hora antes del límite de tolerancia de este turno: su jornada de hoy, no la de ayer. */
    static Instant today(Instant at, int lateMinutes) {
        return at.minus(Duration.ofMinutes(lateMinutes + 60L));
    }

    /**
     * Hubo ya un evento de este mismo turno hoy. "Hoy" = desde una hora antes del límite de tolerancia
     * ({@code at − lateMinutes}): cubre la ventana previa al inicio y deja fuera la jornada de ayer del
     * mismo turno, que queda a más de 12 h.
     */
    // ponytail: margen fijo de 1 h; si una ventana previa al turno pasa de 1 h, leer la del turno.
    static boolean isReentry(Optional<LastEvent> last, UUID shiftId, Instant at, int lateMinutes) {
        return shiftId != null && last.isPresent()
                && shiftId.equals(last.get().shiftId())
                && last.get().at() != null
                && last.get().at().isAfter(at.minus(Duration.ofMinutes(lateMinutes + 60L)));
    }
}
