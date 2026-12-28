package com.condor.nexussoft.timeclock.organization.application;

import com.condor.nexussoft.timeclock.organization.domain.Department;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase;
import com.condor.nexussoft.timeclock.organization.domain.port.out.DepartmentRepositoryPort;
import com.condor.nexussoft.timeclock.shared.domain.ConflictException;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Departamentos: nombre único por empresa, uno o más supervisores que aprueban vacaciones o permisos,
 * y su personal (cada colaborador en a lo más un departamento). El alcance de aprobación que esto
 * implica se aplica en hr (DepartmentScopeQuery).
 */
@Service
public class DepartmentService implements DepartmentManagementUseCase {

    private final DepartmentRepositoryPort departments;

    public DepartmentService(DepartmentRepositoryPort departments) {
        this.departments = departments;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentView> list(UUID tenantId) {
        return departments.findAll(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public DepartmentView get(UUID tenantId, UUID id) {
        return require(tenantId, id);
    }

    @Override
    @Transactional
    public Department create(UUID tenantId, String name, Set<UUID> supervisorIds) {
        Department d = Department.create(tenantId, name, supervisorIds);
        checkName(d, null);
        checkSupervisors(d);
        departments.insert(d);
        return d;
    }

    @Override
    @Transactional
    public Department update(UUID tenantId, UUID id, String name, Set<UUID> supervisorIds) {
        Department d = require(tenantId, id).department().rename(name, supervisorIds);
        checkName(d, id);
        checkSupervisors(d);
        // Quien pasa a supervisar deja de ser parte del personal: no se aprueba a sí mismo.
        departments.removeMembers(tenantId, id, d.supervisorIds());
        departments.update(d);
        return d;
    }

    @Override
    @Transactional
    public void delete(UUID tenantId, UUID id) {
        require(tenantId, id);
        departments.delete(tenantId, id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Person> members(UUID tenantId, UUID id) {
        require(tenantId, id);
        return departments.members(tenantId, id);
    }

    @Override
    @Transactional
    public List<Person> replaceMembers(UUID tenantId, UUID id, List<UUID> userIds) {
        Department d = require(tenantId, id).department();
        Set<UUID> ids = new LinkedHashSet<>(userIds == null ? List.of() : userIds);
        ids.remove(null);
        if (ids.stream().anyMatch(d.supervisorIds()::contains)) {
            throw new DomainException("DEPARTMENT_SUPERVISOR_IS_MEMBER",
                    "Un supervisor no puede ser parte del personal que supervisa.");
        }
        if (departments.countCollaborators(tenantId, ids) != ids.size()) {
            throw new DomainException("DEPARTMENT_MEMBER_NOT_FOUND", "Algún colaborador no existe o está inactivo.");
        }
        departments.replaceMembers(tenantId, id, ids);
        return departments.members(tenantId, id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Candidate> candidates(UUID tenantId) {
        return departments.candidates(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Person> supervisorOptions(UUID tenantId) {
        return departments.supervisorOptions(tenantId);
    }

    private DepartmentView require(UUID tenantId, UUID id) {
        return departments.find(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Departamento", id));
    }

    private void checkName(Department d, UUID exceptId) {
        if (departments.nameTaken(d.tenantId(), d.name(), exceptId)) {
            throw new ConflictException("DEPARTMENT_NAME_TAKEN", "Ya existe un departamento llamado " + d.name() + ".");
        }
    }

    private void checkSupervisors(Department d) {
        if (departments.countEligibleSupervisors(d.tenantId(), d.supervisorIds()) != d.supervisorIds().size()) {
            throw new DomainException("DEPARTMENT_SUPERVISOR_INVALID",
                    "Cada supervisor debe ser un usuario activo que apruebe vacaciones o permisos.");
        }
    }
}
