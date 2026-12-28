package com.condor.nexussoft.timeclock.organization.infrastructure.web;

import com.condor.nexussoft.timeclock.organization.domain.Department;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.DepartmentView;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.Person;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Departamentos y su personal (V46). Requiere {@code department:manage}; acotado al tenant. */
@RestController
@RequestMapping("/api/v1/departments")
@PreAuthorize("hasAuthority('department:manage')")
public class DepartmentController {

    private final DepartmentManagementUseCase departments;

    public DepartmentController(DepartmentManagementUseCase departments) {
        this.departments = departments;
    }

    public record DepartmentRequest(@NotBlank @Size(max = Department.NAME_MAX) String name,
                                    @NotEmpty @Size(max = 50) Set<@NotNull UUID> supervisorIds) {}

    public record MembersRequest(@NotNull @Size(max = DepartmentManagementUseCase.MAX_MEMBERS) List<UUID> userIds) {}

    public record DepartmentResponse(UUID id, String name, List<UUID> supervisorIds, List<String> supervisorNames,
                                     int memberCount) {
        static DepartmentResponse from(DepartmentView v) {
            Department d = v.department();
            return new DepartmentResponse(d.id(), d.name(), List.copyOf(d.supervisorIds()), v.supervisorNames(),
                    v.memberCount());
        }
    }

    public record PersonResponse(UUID id, String fullName, String employeeCode, UUID departmentId) {
        static PersonResponse from(Person p) {
            return new PersonResponse(p.id(), p.fullName(), p.employeeCode(), p.departmentId());
        }
    }

    @GetMapping
    public List<DepartmentResponse> list() {
        return departments.list(tenant()).stream().map(DepartmentResponse::from).toList();
    }

    @GetMapping("/{id}")
    public DepartmentResponse get(@PathVariable UUID id) {
        return DepartmentResponse.from(departments.get(tenant(), id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DepartmentResponse create(@Valid @RequestBody DepartmentRequest r) {
        Department d = departments.create(tenant(), r.name(), r.supervisorIds());
        return DepartmentResponse.from(departments.get(tenant(), d.id()));
    }

    @PutMapping("/{id}")
    public DepartmentResponse update(@PathVariable UUID id, @Valid @RequestBody DepartmentRequest r) {
        departments.update(tenant(), id, r.name(), r.supervisorIds());
        return DepartmentResponse.from(departments.get(tenant(), id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        departments.delete(tenant(), id);
    }

    @GetMapping("/{id}/members")
    public List<PersonResponse> members(@PathVariable UUID id) {
        return departments.members(tenant(), id).stream().map(PersonResponse::from).toList();
    }

    @PutMapping("/{id}/members")
    public List<PersonResponse> replaceMembers(@PathVariable UUID id, @Valid @RequestBody MembersRequest r) {
        return departments.replaceMembers(tenant(), id, r.userIds()).stream().map(PersonResponse::from).toList();
    }

    public record CandidateResponse(UUID id, String fullName, String employeeCode, UUID departmentId,
                                    String departmentName, UUID workSiteId, String workSiteName) {
        static CandidateResponse from(DepartmentManagementUseCase.Candidate c) {
            return new CandidateResponse(c.id(), c.fullName(), c.employeeCode(), c.departmentId(), c.departmentName(),
                    c.workSiteId(), c.workSiteName());
        }
    }

    /** Todo el personal activo, con su departamento y centro, para asignar en lote. */
    @GetMapping("/candidates")
    public List<CandidateResponse> candidates() {
        return departments.candidates(tenant()).stream().map(CandidateResponse::from).toList();
    }

    /** Candidatos a supervisor: usuarios activos que aprueban vacaciones o permisos. */
    @GetMapping("/supervisor-options")
    public List<PersonResponse> supervisorOptions() {
        return departments.supervisorOptions(tenant()).stream().map(PersonResponse::from).toList();
    }

    private UUID tenant() {
        return TenantContext.require();
    }
}
