package com.condor.nexussoft.timeclock.organization.domain.port.out;

import com.condor.nexussoft.timeclock.organization.domain.Department;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.DepartmentView;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.Candidate;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.Person;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepositoryPort {

    List<DepartmentView> findAll(UUID tenantId);

    Optional<DepartmentView> find(UUID tenantId, UUID id);

    boolean nameTaken(UUID tenantId, String name, UUID exceptId);

    void insert(Department d);

    void update(Department d);

    void delete(UUID tenantId, UUID id);

    List<Person> members(UUID tenantId, UUID departmentId);

    /** Deja como personal exactamente {@code userIds}, sacándolos de cualquier otro departamento. */
    void replaceMembers(UUID tenantId, UUID departmentId, Collection<UUID> userIds);

    /** Cuántos de {@code userIds} son colaboradores activos del tenant. */
    int countCollaborators(UUID tenantId, Collection<UUID> userIds);

    void removeMembers(UUID tenantId, UUID departmentId, Collection<UUID> userIds);

    List<Person> supervisorOptions(UUID tenantId);

    List<Candidate> candidates(UUID tenantId);

    /** Cuántos de {@code userIds} pueden supervisar. */
    int countEligibleSupervisors(UUID tenantId, Collection<UUID> userIds);
}
