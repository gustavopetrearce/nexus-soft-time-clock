package com.condor.nexussoft.timeclock.identity.infrastructure.persistence;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface UserJpaRepository extends JpaRepository<UserJpaEntity, UUID>, JpaSpecificationExecutor<UserJpaEntity> {

    Optional<UserJpaEntity> findByTenantIdAndEmail(UUID tenantId, String email);

    Optional<UserJpaEntity> findByPlatformAdminTrueAndEmail(String email);

    @Query(value = "SELECT u.* FROM users u JOIN companies c ON c.id = u.tenant_id AND c.status = 'ACTIVE' "
            + "WHERE u.email = :email AND u.tenant_id IS NOT NULL LIMIT 10", nativeQuery = true)
    List<UserJpaEntity> findInActiveCompaniesByEmail(@Param("email") String email);

    Optional<UserJpaEntity> findByTenantIdAndEmployeeCode(UUID tenantId, String employeeCode);

    // --- Administración de usuarios (BC-01) ---
    boolean existsByTenantIdAndEmail(UUID tenantId, String email);

    boolean existsByTenantIdAndEmployeeCode(UUID tenantId, String employeeCode);

    Optional<UserJpaEntity> findByIdAndTenantId(UUID id, UUID tenantId);

    Page<UserJpaEntity> findByTenantId(UUID tenantId, Pageable pageable);
}
