package com.condor.nexussoft.timeclock.hr.domain.port.in;

import com.condor.nexussoft.timeclock.hr.domain.PagedResult;
import com.condor.nexussoft.timeclock.hr.domain.PayStatus;
import com.condor.nexussoft.timeclock.hr.domain.Permit;
import com.condor.nexussoft.timeclock.hr.domain.PermitFilter;
import com.condor.nexussoft.timeclock.hr.domain.PermitReason;
import com.condor.nexussoft.timeclock.hr.domain.PermitType;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Permisos: solicitud del colaborador, alta de incapacidades por el personal, resolución, cancelación y goce (RR. HH.). */
public interface PermitUseCase {

    /** @param actorId quien consulta: el listado se recorta a su alcance por departamento (V46). */
    PagedResult<Permit> search(UUID tenantId, UUID actorId, PermitFilter filter, int page, int size);

    /** Lista completa (acotada) para reportes que se exportan en el cliente, p. ej. incapacidades. */
    List<Permit> report(UUID tenantId, UUID actorId, PermitFilter filter);

    /** Permisos de un colaborador (su vista "mis permisos"). */
    List<Permit> listForUser(UUID tenantId, UUID userId);

    /** El personal registra una incapacidad (falta + INCAPACIDAD): nace APPROVED. Otro tipo → 400. */
    Permit create(CreateCommand command);

    Permit cancel(CancelCommand command);

    Permit decidePay(DecidePayCommand command);

    /**
     * El colaborador solicita un permiso propio desde la app (no una incapacidad): nace PENDING;
     * las observaciones son obligatorias.
     */
    Permit request(RequestCommand command);

    /** El personal aprueba o rechaza una solicitud PENDING. */
    Permit resolve(ResolveCommand command);

    /**
     * @param payStatus     goce fijado en el alta; {@code null} = pendiente de revisión.
     * @param canDecidePay  si quien registra tiene {@code permit:pay}; sin él, {@code payStatus} debe ser nulo.
     */
    record CreateCommand(UUID tenantId, UUID userId, UUID grantedBy, PermitType type, PermitReason reason,
                         LocalDate startDate, LocalDate endDate, LocalTime timeAt, String notes,
                         PayStatus payStatus, boolean canDecidePay) {}

    record RequestCommand(UUID tenantId, UUID userId, PermitType type, PermitReason reason,
                          LocalDate startDate, LocalDate endDate, LocalTime timeAt, String notes) {}

    record ResolveCommand(UUID tenantId, UUID permitId, UUID resolvedBy, boolean approve, String note) {}

    record CancelCommand(UUID tenantId, UUID permitId, UUID cancelledBy, String note) {}

    /** {@code payStatus} debe ser WITH_PAY o WITHOUT_PAY. */
    record DecidePayCommand(UUID tenantId, UUID permitId, UUID decidedBy, PayStatus payStatus, String note) {}
}
