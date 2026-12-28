package com.condor.nexussoft.timeclock.scheduling.application;

import com.condor.nexussoft.timeclock.scheduling.domain.Shift;
import com.condor.nexussoft.timeclock.scheduling.domain.ShiftAssignment;
import com.condor.nexussoft.timeclock.scheduling.domain.port.in.SchedulingCommands.AssignShiftCommand;
import com.condor.nexussoft.timeclock.scheduling.domain.port.in.SchedulingCommands.UpdateAssignmentCommand;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ScheduleRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ShiftAssignmentRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.ShiftRepositoryPort;
import com.condor.nexussoft.timeclock.scheduling.domain.port.out.TenantDirectoryPort;
import com.condor.nexussoft.timeclock.shared.domain.ConflictException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** No se asignan turnos a colaboradores ni centros de otra empresa. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SchedulingServiceTenantTest {

    @Mock private ScheduleRepositoryPort schedules;
    @Mock private ShiftRepositoryPort shifts;
    @Mock private ShiftAssignmentRepositoryPort assignments;
    @Mock private TenantDirectoryPort directory;

    private SchedulingService service;

    private final UUID tenant = UUID.randomUUID();
    private final UUID shiftId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID siteId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new SchedulingService(schedules, shifts, assignments, directory);
        when(shifts.findByIdAndTenant(shiftId, tenant)).thenReturn(Optional.of(mock(Shift.class)));
        when(directory.tenantUsers(tenant, java.util.List.of(userId))).thenReturn(java.util.Set.of(userId));
        when(directory.isTenantWorkSite(tenant, siteId)).thenReturn(true);
    }

    private AssignShiftCommand command() {
        return new AssignShiftCommand(userId, shiftId, siteId, LocalDate.of(2026, 12, 1), null);
    }

    @Test
    void colaboradorDeOtroTenant_noSeEncuentra() {
        when(directory.tenantUsers(tenant, java.util.List.of(userId))).thenReturn(java.util.Set.of());

        assertThatThrownBy(() -> service.assignShift(tenant, command())).isInstanceOf(ResourceNotFoundException.class);
        verify(assignments, never()).saveAll(any());
    }

    @Test
    void centroDeOtroTenant_noSeEncuentra() {
        when(directory.isTenantWorkSite(tenant, siteId)).thenReturn(false);

        assertThatThrownBy(() -> service.assignShift(tenant, command())).isInstanceOf(ResourceNotFoundException.class);
        verify(assignments, never()).saveAll(any());
    }

    private static final LocalDate INICIO = LocalDate.of(2026, 12, 1);

    private UpdateAssignmentCommand edicion() {
        return new UpdateAssignmentCommand(shiftId, siteId, INICIO, LocalDate.of(2026, 12, 31), null, 1);
    }

    /** Asignación vigente del colaborador al turno de 08:00 a 16:00, sin fin y todos los días. */
    private ShiftAssignment existente() {
        ShiftAssignment a = ShiftAssignment.create(tenant, userId, shiftId, null, INICIO, null);
        Shift turno = new Shift(shiftId, tenant, UUID.randomUUID(), "Matutino", LocalTime.of(8, 0), LocalTime.of(16, 0),
                false, 0, 0, 0, 0, 0);
        when(shifts.findByIdAndTenant(shiftId, tenant)).thenReturn(Optional.of(turno));
        when(shifts.findByIdsAndTenant(any(), any())).thenReturn(List.of(turno));
        when(assignments.findAssignment(a.id(), tenant)).thenReturn(Optional.of(a));
        when(assignments.findCurrentByUsers(List.of(userId), tenant, INICIO)).thenReturn(List.of(a));
        when(assignments.save(any())).thenAnswer(i -> i.getArgument(0));
        return a;
    }

    @Test
    void editar_noChocaConsigoMisma_yConservaIdYColaborador() {
        ShiftAssignment a = existente();

        ShiftAssignment editada = service.updateAssignment(tenant, a.id(), edicion());

        assertThat(editada.id()).isEqualTo(a.id());
        assertThat(editada.userId()).isEqualTo(userId);
        assertThat(editada.validTo()).isEqualTo(LocalDate.of(2026, 12, 31));
        verify(assignments).save(editada);
    }

    @Test
    void editar_queSeEmpalmaConOtra_noGuarda() {
        ShiftAssignment a = existente();
        ShiftAssignment otra = ShiftAssignment.create(tenant, userId, shiftId, null, INICIO, null, Set.of(), 1);
        when(assignments.findCurrentByUsers(List.of(userId), tenant, INICIO)).thenReturn(List.of(a, otra));

        assertThatThrownBy(() -> service.updateAssignment(tenant, a.id(), edicion()))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("No se guardó el cambio");
        verify(assignments, never()).save(any());
    }

    @Test
    void editar_conTurnoOCentroDeOtroTenant_noSeEncuentra() {
        ShiftAssignment a = existente();
        when(directory.isTenantWorkSite(tenant, siteId)).thenReturn(false);
        assertThatThrownBy(() -> service.updateAssignment(tenant, a.id(), edicion())).isInstanceOf(ResourceNotFoundException.class);

        when(directory.isTenantWorkSite(tenant, siteId)).thenReturn(true);
        when(shifts.findByIdAndTenant(shiftId, tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.updateAssignment(tenant, a.id(), edicion())).isInstanceOf(ResourceNotFoundException.class);
        verify(assignments, never()).save(any());
    }

    @Test
    void editarOEliminar_asignacionDeOtroTenant_noSeEncuentra() {
        ShiftAssignment a = existente();
        UUID otroTenant = UUID.randomUUID();

        assertThatThrownBy(() -> service.updateAssignment(otroTenant, a.id(), edicion())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.deleteAssignment(otroTenant, a.id())).isInstanceOf(ResourceNotFoundException.class);
        verify(assignments, never()).save(any());
    }
}
