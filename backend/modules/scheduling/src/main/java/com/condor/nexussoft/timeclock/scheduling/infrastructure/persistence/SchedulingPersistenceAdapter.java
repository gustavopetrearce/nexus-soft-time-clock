package com.condor.nexussoft.timeclock.scheduling.infrastructure.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.util.Collection;
import com.condor.nexussoft.timeclock.scheduling.domain.Schedule;
import com.condor.nexussoft.timeclock.scheduling.domain.ShiftAssignment;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ScheduleRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ShiftAssignmentRepositoryPort;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador de horarios y asignaciones. Los turnos viven en {@link ShiftPersistenceAdapter}. */
@Repository
public class SchedulingPersistenceAdapter implements ScheduleRepositoryPort, ShiftAssignmentRepositoryPort {

    private final ScheduleJpaRepository scheduleRepo;
    private final ShiftAssignmentJpaRepository assignmentRepo;
    private final JdbcTemplate jdbc;

    public SchedulingPersistenceAdapter(ScheduleJpaRepository scheduleRepo,
                                        ShiftAssignmentJpaRepository assignmentRepo, JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.scheduleRepo = scheduleRepo;
        this.assignmentRepo = assignmentRepo;
    }

    // --- Schedule ---
    @Override
    public Schedule save(Schedule s) {
        scheduleRepo.save(new ScheduleJpaEntity(s.id(), s.tenantId(), s.code(), s.name(), s.timezone(), s.status().name()));
        return s;
    }

    @Override
    public Schedule update(Schedule s) {
        ScheduleJpaEntity e = scheduleRepo.findByIdAndTenantId(s.id(), s.tenantId()).orElseThrow();
        e.setName(s.name());
        e.setTimezone(s.timezone());
        e.setStatus(s.status().name());
        scheduleRepo.save(e);
        return s;
    }

    @Override
    public Optional<Schedule> findByIdAndTenant(UUID id, UUID tenantId) {
        return scheduleRepo.findByIdAndTenantId(id, tenantId).map(this::toSchedule);
    }

    @Override
    public boolean existsByTenantAndCode(UUID tenantId, String code) {
        return scheduleRepo.existsByTenantIdAndCodeIgnoreCase(tenantId, code);
    }

    @Override
    public Paged<Schedule> findAllByTenant(UUID tenantId, int page, int size, String search) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by("name").ascending());
        Page<ScheduleJpaEntity> result = (search == null || search.isBlank())
                ? scheduleRepo.findByTenantId(tenantId, pageable)
                : scheduleRepo.findByTenantIdAndNameContainingIgnoreCase(tenantId, search, pageable);
        return new Paged<>(result.map(this::toSchedule).getContent(),
                result.getNumber(), result.getSize(), result.getTotalElements());
    }

    // --- ShiftAssignment ---
    @Override
    public ShiftAssignment save(ShiftAssignment a) {
        assignmentRepo.save(new ShiftAssignmentJpaEntity(a.id(), a.tenantId(), a.userId(), a.shiftId(),
                a.workSiteId(), a.validFrom(), a.validTo(), a.weekdaysMask(), a.everyWeeks()));
        return a;
    }

    @Override
    public Optional<ShiftAssignment> findAssignment(UUID id, UUID tenantId) {
        return assignmentRepo.findByIdAndTenantId(id, tenantId).map(this::toAssignment);
    }

    @Override
    public boolean deleteAssignment(UUID id, UUID tenantId) {
        return assignmentRepo.deleteByIdAndTenantId(id, tenantId) > 0;
    }

    @Override
    public List<ShiftAssignment> findCurrentByUsers(Collection<UUID> userIds, UUID tenantId, LocalDate from) {
        return userIds.isEmpty() ? List.of()
                : assignmentRepo.findCurrentByUsers(userIds, tenantId, from).stream().map(this::toAssignment).toList();
    }

    /** JDBC en lote: {@code save} de JPA con id asignado haría un SELECT antes de cada INSERT. */
    @Override
    public void saveAll(List<ShiftAssignment> list) {
        jdbc.batchUpdate("INSERT INTO shift_assignments (id, tenant_id, user_id, shift_id, work_site_id, valid_from,"
                        + " valid_to, weekdays, every_weeks) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", list, 200,
                (ps, a) -> {
                    ps.setObject(1, a.id());
                    ps.setObject(2, a.tenantId());
                    ps.setObject(3, a.userId());
                    ps.setObject(4, a.shiftId());
                    ps.setObject(5, a.workSiteId());
                    ps.setObject(6, a.validFrom());
                    ps.setObject(7, a.validTo());
                    ps.setObject(8, a.weekdaysMask() == null ? null : a.weekdaysMask().shortValue(), java.sql.Types.SMALLINT);
                    ps.setShort(9, (short) a.everyWeeks());
                });
    }

    @Override
    public List<ShiftAssignment> findByUserAndTenant(UUID userId, UUID tenantId) {
        return assignmentRepo.findByUserIdAndTenantIdOrderByValidFromDescIdAsc(userId, tenantId).stream().map(this::toAssignment).toList();
    }

    private Schedule toSchedule(ScheduleJpaEntity e) {
        return new Schedule(e.getId(), e.getTenantId(), e.getCode(), e.getName(), e.getTimezone(),
                Schedule.Status.valueOf(e.getStatus()));
    }

    private ShiftAssignment toAssignment(ShiftAssignmentJpaEntity e) {
        return new ShiftAssignment(e.getId(), e.getTenantId(), e.getUserId(), e.getShiftId(),
                e.getWorkSiteId(), e.getValidFrom(), e.getValidTo(),
                ShiftAssignment.weekdaysFromMask(e.getWeekdays()), e.getEveryWeeks());
    }
}
