package com.condor.nexussoft.timeclock.scheduling.infrastructure.persistence;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDate;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShiftAssignmentJpaRepository extends JpaRepository<ShiftAssignmentJpaEntity, UUID> {

    Optional<ShiftAssignmentJpaEntity> findByIdAndTenantId(UUID id, UUID tenantId);

    long deleteByIdAndTenantId(UUID id, UUID tenantId);

    /**
     * Orden explícito: sin él Postgres devuelve las filas en el orden que le conviene y la respuesta
     * de {@code GET /api/v1/shift-assignments} varía entre llamadas. La vigencia más reciente primero.
     */
    List<ShiftAssignmentJpaEntity> findByUserIdAndTenantIdOrderByValidFromDescIdAsc(UUID userId, UUID tenantId);

    /** Usa ix_shift_assign_user_valid (tenant_id, user_id, valid_from, valid_to). */
    @Query("select a from ShiftAssignmentJpaEntity a where a.tenantId = :tenant and a.userId in :users"
            + " and (a.validTo is null or a.validTo >= :from)")
    List<ShiftAssignmentJpaEntity> findCurrentByUsers(@Param("users") Collection<UUID> users,
                                                      @Param("tenant") UUID tenant, @Param("from") LocalDate from);
}
