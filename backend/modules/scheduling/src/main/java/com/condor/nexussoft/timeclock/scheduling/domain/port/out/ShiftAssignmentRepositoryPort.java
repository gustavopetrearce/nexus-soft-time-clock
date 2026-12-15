package com.condor.nexussoft.timeclock.scheduling.domain.port.out;

import java.time.LocalDate;
import java.util.Collection;
import com.condor.nexussoft.timeclock.scheduling.domain.ShiftAssignment;

import java.util.List;
import java.util.UUID;

public interface ShiftAssignmentRepositoryPort {

    ShiftAssignment save(ShiftAssignment assignment);

    List<ShiftAssignment> findByUserAndTenant(UUID userId, UUID tenantId);

    /** Las de esos colaboradores que siguen vigentes en {@code from} o después (una sola consulta). */
    List<ShiftAssignment> findCurrentByUsers(Collection<UUID> userIds, UUID tenantId, LocalDate from);

    /** Inserta todas en un solo lote. */
    void saveAll(List<ShiftAssignment> assignments);
}
