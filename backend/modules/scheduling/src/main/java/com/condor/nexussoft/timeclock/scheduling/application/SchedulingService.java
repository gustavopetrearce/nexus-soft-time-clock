package com.condor.nexussoft.timeclock.scheduling.application;

import java.util.Map;
import java.time.LocalDate;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.Locale;
import java.util.ArrayList;
import java.time.format.TextStyle;
import java.time.format.DateTimeFormatter;
import java.time.LocalTime;
import java.time.DayOfWeek;
import com.condor.nexussoft.timeclock.shared.domain.ConflictException;
import com.condor.nexussoft.timeclock.scheduling.domain.Schedule;
import com.condor.nexussoft.timeclock.scheduling.domain.Shift;
import com.condor.nexussoft.timeclock.scheduling.domain.ShiftAssignment;
import com.condor.nexussoft.timeclock.scheduling.domain.port.in.SchedulingCommands;
import com.condor.nexussoft.timeclock.scheduling.domain.port.in.SchedulingUseCase;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ScheduleRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ShiftAssignmentRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ShiftRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.TenantDirectoryPort;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.Paged;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class SchedulingService implements SchedulingUseCase {

    private final ScheduleRepositoryPort schedules;
    private final ShiftRepositoryPort shifts;
    private final ShiftAssignmentRepositoryPort assignments;
    private final TenantDirectoryPort directory;

    public SchedulingService(ScheduleRepositoryPort schedules, ShiftRepositoryPort shifts,
                             ShiftAssignmentRepositoryPort assignments, TenantDirectoryPort directory) {
        this.schedules = schedules;
        this.shifts = shifts;
        this.assignments = assignments;
        this.directory = directory;
    }

    @Override
    @Transactional
    public Schedule createSchedule(UUID tenantId, SchedulingCommands.CreateScheduleCommand c) {
        if (schedules.existsByTenantAndCode(tenantId, c.code())) {
            throw new DomainException("DUPLICATE_CODE", "Ya existe un horario con el código " + c.code());
        }
        return schedules.save(Schedule.create(tenantId, c.code(), c.name(), c.timezone()));
    }

    @Override
    @Transactional
    public Schedule updateSchedule(UUID tenantId, UUID id, SchedulingCommands.UpdateScheduleCommand c) {
        Schedule schedule = requireSchedule(tenantId, id);
        Schedule.Status status = c.status() == null ? null : Schedule.Status.valueOf(c.status());
        schedule.update(c.name(), c.timezone(), status);
        return schedules.update(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public Schedule getSchedule(UUID tenantId, UUID id) {
        return requireSchedule(tenantId, id);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Schedule> findSchedule(UUID tenantId, UUID id) {
        return schedules.findByIdAndTenant(id, tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public Paged<Schedule> listSchedules(UUID tenantId, int page, int size, String search) {
        return schedules.findAllByTenant(tenantId, page, size, search);
    }

    @Override
    @Transactional
    public Shift createShift(UUID tenantId, UUID scheduleId, SchedulingCommands.ShiftData d,
                             SchedulingCommands.BreakRules rules) {
        requireSchedule(tenantId, scheduleId);   // valida pertenencia del horario al tenant
        Shift shift = Shift.create(tenantId, scheduleId, d.name(), d.startTime(), d.endTime(),
                d.crossesMidnight(), d.breakMinutes(), d.lateToleranceMin(), d.earlyToleranceMin(),
                d.windowBeforeMin(), d.windowAfterMin());
        if (rules != null) {
            shift.setBreakRules(rules.restricted(), rules.breakTypeIds());
        }
        shift.setWorkdayType(d.workdayType());
        return shifts.save(shift);
    }

    @Override
    @Transactional
    public Shift updateShift(UUID tenantId, UUID shiftId, SchedulingCommands.ShiftData d,
                             SchedulingCommands.BreakRules rules) {
        Shift shift = shifts.findByIdAndTenant(shiftId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Turno", shiftId));
        shift.update(d.name(), d.startTime(), d.endTime(), d.crossesMidnight(), d.breakMinutes(),
                d.lateToleranceMin(), d.earlyToleranceMin(), d.windowBeforeMin(), d.windowAfterMin());
        if (rules != null) {
            shift.setBreakRules(rules.restricted(), rules.breakTypeIds());
        }
        shift.setWorkdayType(d.workdayType());
        return shifts.update(shift);
    }

    @Override
    @Transactional(readOnly = true)
    public Shift getShift(UUID tenantId, UUID shiftId) {
        return shifts.findByIdAndTenant(shiftId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Turno", shiftId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Shift> findShift(UUID tenantId, UUID shiftId) {
        return shifts.findByIdAndTenant(shiftId, tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Shift> listShifts(UUID tenantId, UUID scheduleId) {
        requireSchedule(tenantId, scheduleId);
        return shifts.findByScheduleAndTenant(scheduleId, tenantId);
    }

    @Override
    @Transactional
    public ShiftAssignment assignShift(UUID tenantId, SchedulingCommands.AssignShiftCommand c) {
        return assign(tenantId, List.of(c.userId()), c.shiftId(), c.workSiteId(), c.validFrom(), c.validTo(),
                c.weekdays(), c.everyWeeks()).get(0);
    }

    @Override
    @Transactional
    public List<ShiftAssignment> assignShiftToMany(UUID tenantId, SchedulingCommands.AssignShiftToManyCommand c) {
        return assign(tenantId, c.userIds().stream().distinct().toList(), c.shiftId(), c.workSiteId(), c.validFrom(),
                c.validTo(), c.weekdays(), c.everyWeeks());
    }

    private static final int MAX_LISTED = 10;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Todo o nada. Consultas fijas sin importar cuántos colaboradores: turno, centro, usuarios del
     * tenant, asignaciones vigentes de todos, sus turnos y (solo si chocan) los nombres; luego un
     * INSERT en lote. Si alguna se empalma, 409 con todos los empalmes en el mensaje.
     */
    private List<ShiftAssignment> assign(UUID tenantId, List<UUID> userIds, UUID shiftId, UUID workSiteId,
                                         LocalDate validFrom, LocalDate validTo, Set<DayOfWeek> weekdays, int everyWeeks) {
        Shift shift = requireShiftAndSite(tenantId, shiftId, workSiteId);
        Set<UUID> known = directory.tenantUsers(tenantId, userIds);
        userIds.stream().filter(id -> !known.contains(id)).findFirst().ifPresent(id -> {
            throw new ResourceNotFoundException("Colaborador", id);
        });

        List<ShiftAssignment> created = userIds.stream()
                .map(u -> ShiftAssignment.create(tenantId, u, shiftId, workSiteId, validFrom, validTo, weekdays, everyWeeks))
                .toList();
        requireNoOverlap(tenantId, shift, created, "No se asignó el turno a nadie porque se empalma con otro que ya tienen. ");
        assignments.saveAll(created);
        return created;
    }

    @Override
    @Transactional
    public ShiftAssignment updateAssignment(UUID tenantId, UUID id, SchedulingCommands.UpdateAssignmentCommand c) {
        ShiftAssignment existing = assignments.findAssignment(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Asignación", id));
        Shift shift = requireShiftAndSite(tenantId, c.shiftId(), c.workSiteId());
        ShiftAssignment edited = new ShiftAssignment(id, tenantId, existing.userId(), c.shiftId(), c.workSiteId(),
                c.validFrom(), c.validTo(), c.weekdays(), c.everyWeeks());
        requireNoOverlap(tenantId, shift, List.of(edited), "No se guardó el cambio porque el turno se empalma con otro. ");
        return assignments.save(edited);
    }

    @Override
    @Transactional
    public void deleteAssignment(UUID tenantId, UUID id) {
        if (!assignments.deleteAssignment(id, tenantId)) {
            throw new ResourceNotFoundException("Asignación", id);
        }
    }

    private Shift requireShiftAndSite(UUID tenantId, UUID shiftId, UUID workSiteId) {
        Shift shift = shifts.findByIdAndTenant(shiftId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Turno", shiftId));
        if (workSiteId != null && !directory.isTenantWorkSite(tenantId, workSiteId)) {
            throw new ResourceNotFoundException("Centro de trabajo", workSiteId);
        }
        return shift;
    }

    /**
     * 409 con todos los empalmes de {@code candidates} (todas del turno {@code shift} y con la misma
     * vigencia) contra lo que ya tiene cada colaborador. Al editar, la asignación no choca consigo misma.
     */
    private void requireNoOverlap(UUID tenantId, Shift shift, List<ShiftAssignment> candidates, String intro) {
        List<UUID> userIds = candidates.stream().map(ShiftAssignment::userId).toList();
        LocalDate validFrom = candidates.get(0).validFrom();
        Map<UUID, List<ShiftAssignment>> current = assignments.findCurrentByUsers(userIds, tenantId, validFrom).stream()
                .collect(Collectors.groupingBy(ShiftAssignment::userId));
        Map<UUID, Shift> shiftsById = shifts.findByIdsAndTenant(current.values().stream().flatMap(List::stream)
                        .map(ShiftAssignment::shiftId).collect(Collectors.toSet()), tenantId).stream()
                .collect(Collectors.toMap(Shift::id, x -> x));

        record Clash(UUID userId, ShiftAssignment existing, Shift other, Set<DayOfWeek> days, int[] range) {}
        List<Clash> clashes = new ArrayList<>();
        for (ShiftAssignment a : candidates) {
            for (ShiftAssignment existing : current.getOrDefault(a.userId(), List.of())) {
                if (existing.id().equals(a.id())) continue;
                Set<DayOfWeek> days = a.sharedDays(existing);
                Shift other = shiftsById.get(existing.shiftId());
                int[] range = days.isEmpty() || other == null ? null : shift.overlapWith(other);
                if (range != null) clashes.add(new Clash(a.userId(), existing, other, days, range));
            }
        }
        if (!clashes.isEmpty()) {
            Map<UUID, String> names = directory.userNames(tenantId, clashes.stream().map(Clash::userId).distinct().toList());
            List<String> lines = clashes.stream().map(k -> names.getOrDefault(k.userId(), String.valueOf(k.userId()))
                    + " ya tiene «" + k.other().name() + "» (" + hhmm(k.other().startTime()) + "–" + hhmm(k.other().endTime())
                    + ", desde " + k.existing().validFrom().format(DATE)
                    + (k.existing().validTo() == null ? "" : " hasta " + k.existing().validTo().format(DATE))
                    + "): se empalma " + dayList(k.days()) + " de " + minute(k.range()[0]) + " a " + minute(k.range()[1]))
                    .toList();
            String more = lines.size() > MAX_LISTED ? "; y " + (lines.size() - MAX_LISTED) + " más" : "";
            throw new ConflictException("SHIFT_OVERLAP",
                    intro + String.join("; ", lines.subList(0, Math.min(MAX_LISTED, lines.size()))) + more
                            + ". Elige días distintos o ponle fecha de fin al turno que ya existe.");
        }
    }

    private static String dayList(Set<DayOfWeek> days) {
        if (days.size() == 7) return "todos los días";
        return days.stream().sorted()
                .map(d -> d.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("es")).replace(".", ""))
                .collect(Collectors.joining(", "));
    }

    private static String hhmm(LocalTime t) {
        return t.format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    private static String minute(int m) {
        return hhmm(LocalTime.of((m / 60) % 24, m % 60));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShiftAssignment> listAssignments(UUID tenantId, UUID userId) {
        return assignments.findByUserAndTenant(userId, tenantId);
    }

    private Schedule requireSchedule(UUID tenantId, UUID id) {
        return schedules.findByIdAndTenant(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Horario", id));
    }
}
