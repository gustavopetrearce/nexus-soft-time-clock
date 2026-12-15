package com.condor.nexussoft.timeclock.notifications.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationJpaRepository extends JpaRepository<NotificationJpaEntity, UUID> {

    Page<NotificationJpaEntity> findByTenantIdAndUserId(UUID tenantId, UUID userId, Pageable pageable);

    long countByTenantIdAndUserIdAndStatusNot(UUID tenantId, UUID userId, String status);

    @Modifying
    @Query(value = "UPDATE notifications SET status = 'READ', read_at = now() "
            + "WHERE tenant_id = :tenant AND user_id = :user AND status <> 'READ'", nativeQuery = true)
    int markAllRead(@Param("tenant") UUID tenantId, @Param("user") UUID userId);
}
