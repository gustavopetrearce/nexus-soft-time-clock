package com.condor.nexussoft.timeclock.hr.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeProfileJpaRepository extends JpaRepository<EmployeeProfileJpaEntity, UUID> {

    boolean existsByTenantIdAndCurpAndUserIdNot(UUID tenantId, String curp, UUID userId);
}
