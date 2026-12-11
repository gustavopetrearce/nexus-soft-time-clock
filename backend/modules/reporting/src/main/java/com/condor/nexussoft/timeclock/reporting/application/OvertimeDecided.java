package com.condor.nexussoft.timeclock.reporting.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Un supervisor aprobó o rechazó tiempo extra (V44). Se publica al decidir y lo consume el aviso
 * por correo al colaborador, solo si la transacción se confirma.
 *
 * @param decision {@code APPROVED} o {@code REJECTED}
 */
public record OvertimeDecided(UUID tenantId, UUID approverId, String decision, String note, List<Item> items) {

    /** Una jornada decidida. {@code approvedMinutes} es nulo si se rechazó. */
    public record Item(UUID userId, LocalDate workDate, int payableMinutes, Integer approvedMinutes) {
    }
}
