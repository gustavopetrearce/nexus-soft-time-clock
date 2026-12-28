package com.condor.nexussoft.timeclock.organization.infrastructure.persistence;

import com.condor.nexussoft.timeclock.organization.domain.Department;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.DepartmentView;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.Candidate;
import com.condor.nexussoft.timeclock.organization.domain.port.in.DepartmentManagementUseCase.Person;
import com.condor.nexussoft.timeclock.organization.domain.port.out.DepartmentRepositoryPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Departamentos con SQL directo: nombres y permisos de los usuarios viven en identity, y se leen
 * aquí sin crear dependencia de compilación entre módulos (mismo criterio que hr).
 */
@Repository
public class DepartmentPersistenceAdapter implements DepartmentRepositoryPort {

    private static final String VIEW = """
            select d.id, d.tenant_id, d.name,
                   array(select ds.user_id from department_supervisors ds where ds.department_id = d.id) as supervisor_ids,
                   array(select trim(concat(s.first_name, ' ', s.last_name)) from department_supervisors ds
                         join users s on s.id = ds.user_id where ds.department_id = d.id order by 1) as supervisor_names,
                   (select count(*) from department_members m where m.department_id = d.id) as members
            from departments d
            where d.tenant_id = :tenant""";

    private static final String PERSON = """
            select u.id, trim(concat(u.first_name, ' ', u.last_name)) as full_name, u.employee_code,
                   m.department_id
            from users u left join department_members m on m.user_id = u.id""";

    private final NamedParameterJdbcTemplate jdbc;

    public DepartmentPersistenceAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<DepartmentView> findAll(UUID tenantId) {
        return jdbc.query(VIEW + " order by lower(d.name)", Map.of("tenant", tenantId), DepartmentPersistenceAdapter::view);
    }

    @Override
    public Optional<DepartmentView> find(UUID tenantId, UUID id) {
        return jdbc.query(VIEW + " and d.id = :id", Map.of("tenant", tenantId, "id", id), DepartmentPersistenceAdapter::view)
                .stream().findFirst();
    }

    @Override
    public boolean nameTaken(UUID tenantId, String name, UUID exceptId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenant", tenantId).addValue("name", name)
                .addValue("except", exceptId);
        Integer n = jdbc.queryForObject("""
                select count(*) from departments
                where tenant_id = :tenant and lower(name) = lower(:name)
                  and (cast(:except as uuid) is null or id <> cast(:except as uuid))""", p, Integer.class);
        return n != null && n > 0;
    }

    @Override
    public void insert(Department d) {
        jdbc.update("insert into departments (id, tenant_id, name) values (:id, :tenant, :name)", params(d));
        insertSupervisors(d);
    }

    @Override
    public void update(Department d) {
        jdbc.update("update departments set name = :name where id = :id and tenant_id = :tenant", params(d));
        jdbc.update("delete from department_supervisors where department_id = :id and tenant_id = :tenant", params(d));
        insertSupervisors(d);
    }

    private void insertSupervisors(Department d) {
        jdbc.batchUpdate("insert into department_supervisors (department_id, user_id, tenant_id) values (:id, :user, :tenant)",
                d.supervisorIds().stream().map(u -> params(d).addValue("user", u)).toArray(MapSqlParameterSource[]::new));
    }

    @Override
    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from departments where id = :id and tenant_id = :tenant", Map.of("id", id, "tenant", tenantId));
    }

    @Override
    public List<Person> members(UUID tenantId, UUID departmentId) {
        return jdbc.query(PERSON + " where u.tenant_id = :tenant and m.department_id = :dep order by full_name",
                Map.of("tenant", tenantId, "dep", departmentId), DepartmentPersistenceAdapter::person);
    }

    @Override
    public void replaceMembers(UUID tenantId, UUID departmentId, Collection<UUID> userIds) {
        jdbc.update("delete from department_members where tenant_id = :tenant and department_id = :dep",
                Map.of("tenant", tenantId, "dep", departmentId));
        if (userIds.isEmpty()) return;
        // Un colaborador pertenece a lo más a un departamento: si estaba en otro, se mueve.
        MapSqlParameterSource[] rows = userIds.stream()
                .map(u -> new MapSqlParameterSource("user", u).addValue("dep", departmentId).addValue("tenant", tenantId))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("""
                insert into department_members (user_id, department_id, tenant_id) values (:user, :dep, :tenant)
                on conflict (user_id) do update set department_id = excluded.department_id""", rows);
    }

    @Override
    public int countCollaborators(UUID tenantId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) return 0;
        Integer n = jdbc.queryForObject("""
                select count(*) from users
                where tenant_id = :tenant and id in (:ids) and is_platform_admin = false and status <> 'INACTIVE'""",
                new MapSqlParameterSource("tenant", tenantId).addValue("ids", userIds), Integer.class);
        return n == null ? 0 : n;
    }

    @Override
    public void removeMembers(UUID tenantId, UUID departmentId, Collection<UUID> userIds) {
        jdbc.update("delete from department_members where tenant_id = :tenant and department_id = :dep and user_id in (:users)",
                Map.of("tenant", tenantId, "dep", departmentId, "users", userIds));
    }

    /** Activo, del tenant y con un rol que aprueba vacaciones o permisos. */
    private static final String ELIGIBLE = """
             u.tenant_id = :tenant and u.is_platform_admin = false and u.status <> 'INACTIVE'
               and exists (select 1 from user_roles ur
                           join role_permissions rp on rp.role_id = ur.role_id
                           join permissions p on p.id = rp.permission_id
                           where ur.user_id = u.id and p.code in ('vacation:approve','permit:manage'))""";

    /** Tope del selector, como los demás catálogos (DirectoryOptionsQuery.MAX_LIMIT). */
    private static final int MAX_OPTIONS = 500;

    @Override
    public List<Person> supervisorOptions(UUID tenantId) {
        return jdbc.query(PERSON + " where " + ELIGIBLE + " order by full_name limit " + MAX_OPTIONS,
                Map.of("tenant", tenantId), DepartmentPersistenceAdapter::person);
    }

    @Override
    public int countEligibleSupervisors(UUID tenantId, Collection<UUID> userIds) {
        Integer n = jdbc.queryForObject("select count(*) from users u where u.id in (:users) and " + ELIGIBLE,
                Map.of("tenant", tenantId, "users", userIds), Integer.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource params(Department d) {
        return new MapSqlParameterSource("id", d.id()).addValue("tenant", d.tenantId())
                .addValue("name", d.name());
    }

    private static DepartmentView view(ResultSet rs, int i) throws SQLException {
        return new DepartmentView(
                new Department(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                        rs.getString("name"), Set.of((UUID[]) rs.getArray("supervisor_ids").getArray())),
                List.of((String[]) rs.getArray("supervisor_names").getArray()), rs.getInt("members"));
    }

    @Override
    public List<Candidate> candidates(UUID tenantId) {
        // Centro: el del contrato vigente más reciente (V33); sin contrato, sin centro.
        return jdbc.query("""
                select u.id, trim(concat(u.first_name, ' ', u.last_name)) as full_name, u.employee_code,
                       m.department_id, d.name as department_name, c.work_site_id, w.name as work_site_name
                from users u
                left join department_members m on m.user_id = u.id
                left join departments d on d.id = m.department_id
                left join lateral (
                    select ec.work_site_id from employment_contracts ec
                    where ec.user_id = u.id and ec.tenant_id = u.tenant_id and ec.status = 'ACTIVE'
                    order by ec.starts_on desc limit 1) c on true
                left join work_sites w on w.id = c.work_site_id
                where u.tenant_id = :tenant and u.is_platform_admin = false and u.status <> 'INACTIVE'
                order by full_name, u.id
                limit :max""",
                Map.of("tenant", tenantId, "max", DepartmentManagementUseCase.MAX_MEMBERS),
                (rs, i) -> new Candidate(rs.getObject("id", UUID.class), rs.getString("full_name"),
                        rs.getString("employee_code"), rs.getObject("department_id", UUID.class),
                        rs.getString("department_name"), rs.getObject("work_site_id", UUID.class),
                        rs.getString("work_site_name")));
    }

    private static Person person(ResultSet rs, int i) throws SQLException {
        return new Person(rs.getObject("id", UUID.class), rs.getString("full_name"), rs.getString("employee_code"),
                rs.getObject("department_id", UUID.class));
    }
}
