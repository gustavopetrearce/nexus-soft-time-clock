package com.condor.nexussoft.timeclock.organization.domain.port.in;

import com.condor.nexussoft.timeclock.organization.domain.Department;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Administración de departamentos y su personal (V46), acotada al tenant. */
public interface DepartmentManagementUseCase {

    /**
     * Tope de personal por operación: candidatos que se traen y miembros que se guardan de una vez.
     * Mayor que el de los catálogos (500) porque el selector en lote debe ver a todo el personal.
     */
    int MAX_MEMBERS = 20_000;

    List<DepartmentView> list(UUID tenantId);

    DepartmentView get(UUID tenantId, UUID id);

    Department create(UUID tenantId, String name, Set<UUID> supervisorIds);

    Department update(UUID tenantId, UUID id, String name, Set<UUID> supervisorIds);

    void delete(UUID tenantId, UUID id);

    /** Personal del departamento. */
    List<Person> members(UUID tenantId, UUID id);

    /**
     * Reemplaza el personal del departamento. Un colaborador pertenece a lo más a uno: si estaba en
     * otro, se mueve a este. Un supervisor no puede ser parte del personal que supervisa.
     */
    List<Person> replaceMembers(UUID tenantId, UUID id, List<UUID> userIds);

    /** Usuarios que pueden supervisar: los que aprueban vacaciones o permisos. */
    List<Person> supervisorOptions(UUID tenantId);

    /**
     * Todos los colaboradores activos con su departamento actual y el centro de su contrato vigente,
     * para elegir personal en lote (buscar, filtrar y marcar todos los que se ven).
     */
    List<Candidate> candidates(UUID tenantId);

    record Person(UUID id, String fullName, String employeeCode, UUID departmentId) {}

    record Candidate(UUID id, String fullName, String employeeCode, UUID departmentId, String departmentName,
                     UUID workSiteId, String workSiteName) {}

    record DepartmentView(Department department, List<String> supervisorNames, int memberCount) {}
}
