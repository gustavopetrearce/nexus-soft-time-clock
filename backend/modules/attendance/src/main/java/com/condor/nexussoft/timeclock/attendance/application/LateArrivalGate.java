package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.port.out.CompanyPolicyPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.LatePermitPort;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator.LastEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * ¿Una ENTRADA con retardo debe esperar la aprobación del supervisor? (V47). Sí, si la empresa lo
 * exige y el colaborador no tiene un permiso de entrada tarde aprobado para ese día. Lo comparten el
 * registro normal y el de sistemas externos.
 */
@Component
public class LateArrivalGate {

    private final CompanyPolicyPort companyPolicy;
    private final LatePermitPort latePermits;

    public LateArrivalGate(CompanyPolicyPort companyPolicy, LatePermitPort latePermits) {
        this.companyPolicy = companyPolicy;
        this.latePermits = latePermits;
    }

    /**
     * {@code last}: último evento de la jornada antes de esta ENTRADA. Volver a entrar al mismo turno
     * tras una SALIDA no es llegar tarde: ese retardo se mide contra el inicio del turno y saldría de
     * horas, así que no se detiene la jornada por él.
     */
    public boolean requiresApproval(UUID tenantId, UUID userId, UUID workSiteId, Instant at,
                                    Optional<LastEvent> last, UUID shiftId, int lateMinutes) {
        return !isReentry(last, shiftId, at, lateMinutes)
                && companyPolicy.find(tenantId).requireLateApproval()
                && !latePermits.hasApprovedLateArrival(tenantId, userId, workSiteId, at);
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
