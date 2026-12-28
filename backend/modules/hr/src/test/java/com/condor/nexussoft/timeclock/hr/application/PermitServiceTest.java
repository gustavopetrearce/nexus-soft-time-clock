package com.condor.nexussoft.timeclock.hr.application;

import com.condor.nexussoft.timeclock.hr.domain.port.out.DepartmentScopePort;

import com.condor.nexussoft.timeclock.hr.domain.PayStatus;
import com.condor.nexussoft.timeclock.hr.domain.Permit;
import com.condor.nexussoft.timeclock.hr.domain.PermitReason;
import com.condor.nexussoft.timeclock.hr.domain.PermitStatus;
import com.condor.nexussoft.timeclock.hr.domain.PermitType;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase.CancelCommand;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase.CreateCommand;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase.DecidePayCommand;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase.RequestCommand;
import com.condor.nexussoft.timeclock.hr.domain.port.in.PermitUseCase.ResolveCommand;
import com.condor.nexussoft.timeclock.hr.domain.port.out.PermitRepositoryPort;
import com.condor.nexussoft.timeclock.hr.domain.port.out.VacationPolicyRepositoryPort;
import com.condor.nexussoft.timeclock.shared.domain.AuthorizationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PermitServiceTest {

    /** Lunes. */
    private static final LocalDate MON = LocalDate.of(2026, 11, 16);

    @Mock
    private PermitRepositoryPort permits;
    @Mock
    private VacationPolicyRepositoryPort policies;

    private PermitService service;

    private final UUID tenant = UUID.randomUUID();
    private final UUID employee = UUID.randomUUID();
    private final UUID supervisor = UUID.randomUUID();
    private final UUID hr = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new PermitService(permits, policies, DepartmentScopePort.unrestricted(), e -> { });
        when(permits.isCollaborator(tenant, employee)).thenReturn(true);
        when(policies.findByTenant(tenant)).thenReturn(Optional.empty());   // defaults: solo hábiles
        when(permits.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    /** Alta del personal: solo incapacidades (V40). */
    private CreateCommand incapacity(LocalDate start, LocalDate end, PayStatus pay, boolean canPay) {
        return new CreateCommand(tenant, employee, hr, PermitType.ABSENCE, PermitReason.INCAPACIDAD,
                start, end, null, "  ", pay, canPay);
    }

    /** Solicitud del colaborador. */
    private RequestCommand request(PermitType type, PermitReason reason, LocalDate start, LocalDate end,
                                   LocalTime time, String notes) {
        return new RequestCommand(tenant, employee, type, reason, start, end, time, notes);
    }

    private RequestCommand absence(LocalDate start, LocalDate end) {
        return request(PermitType.ABSENCE, PermitReason.FAMILIAR, start, end, null, "boda de mi hermana");
    }

    // ---- nadie decide lo suyo ----

    @Test
    void nadieDecideSusPropiosPermisos_niAunSinRecorteDeDepartamento() {
        Permit propio = service.request(absence(MON.plusWeeks(260), MON.plusWeeks(260)));
        when(permits.find(tenant, propio.id())).thenReturn(Optional.of(propio));

        assertThatThrownBy(() -> service.resolve(new ResolveCommand(tenant, propio.id(), employee, true, null)))
                .isInstanceOf(AuthorizationException.class);
        assertThatThrownBy(() -> service.create(new CreateCommand(tenant, employee, employee, PermitType.ABSENCE,
                PermitReason.INCAPACIDAD, MON, MON, null, null, null, false)))
                .isInstanceOf(AuthorizationException.class);
        assertThat(service.resolve(new ResolveCommand(tenant, propio.id(), supervisor, true, null)).status())
                .isEqualTo(PermitStatus.APPROVED);
    }

    // ---- alta del personal: solo incapacidades ----

    @Test
    void personal_registraIncapacidad_naceAprobadaPendienteDeGoce_yCuentaDiasHabiles() {
        // lunes → domingo: 5 días hábiles con la política por defecto.
        Permit p = service.create(incapacity(MON, MON.plusDays(6), null, false));

        assertThat(p.status()).isEqualTo(PermitStatus.APPROVED);
        assertThat(p.reason()).isEqualTo(PermitReason.INCAPACIDAD);
        assertThat(p.payStatus()).isEqualTo(PayStatus.PENDING_REVIEW);
        assertThat(p.payDecidedBy()).isNull();
        assertThat(p.days()).isEqualTo(5);
        assertThat(p.grantedBy()).isEqualTo(hr);
        assertThat(p.requestedBy()).isNull();
        assertThat(p.notes()).isNull();
    }

    @Test
    void personal_noRegistraOtrosPermisos() {
        assertThatThrownBy(() -> service.create(new CreateCommand(tenant, employee, supervisor, PermitType.ABSENCE,
                PermitReason.PERSONAL, MON, MON, null, null, null, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("solicita el colaborador");
        assertThatThrownBy(() -> service.create(new CreateCommand(tenant, employee, supervisor, PermitType.LATE_ARRIVAL,
                PermitReason.INCAPACIDAD, MON, MON, LocalTime.of(10, 0), null, null, false)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(permits, never()).save(any());
    }

    @Test
    void incapacidad_noLlevaHora_niPeriodoInvertido() {
        assertThatThrownBy(() -> service.create(new CreateCommand(tenant, employee, hr, PermitType.ABSENCE,
                PermitReason.INCAPACIDAD, MON, MON, LocalTime.NOON, null, null, false)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(incapacity(MON, MON.minusDays(1), null, false)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void incapacidad_traslapadaConOtraFaltaAprobada_esConflicto() {
        when(permits.overlaps(tenant, employee, PermitType.ABSENCE, MON, MON)).thenReturn(true);

        assertThatThrownBy(() -> service.create(incapacity(MON, MON, null, false)))
                .isInstanceOf(IllegalStateException.class);
        verify(permits, never()).save(any());
    }

    @Test
    void colaboradorDeOtroTenant_noSeEncuentra() {
        when(permits.isCollaborator(tenant, employee)).thenReturn(false);

        assertThatThrownBy(() -> service.create(incapacity(MON, MON, null, false)))
                .isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.request(absence(MON, MON)))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void goceEnElAlta_soloConPermitPay() {
        assertThatThrownBy(() -> service.create(incapacity(MON, MON, PayStatus.WITH_PAY, false)))
                .isInstanceOf(AuthorizationException.class);

        Permit p = service.create(incapacity(MON, MON, PayStatus.WITH_PAY, true));
        assertThat(p.payStatus()).isEqualTo(PayStatus.WITH_PAY);
        assertThat(p.payDecidedBy()).isEqualTo(hr);
        assertThat(p.payDecidedAt()).isNotNull();
    }

    // ---- solicitud del colaborador (V40) ----

    @Test
    void solicitud_nacePendiente_conQuienLaPidio() {
        Permit p = service.request(request(PermitType.LATE_ARRIVAL, PermitReason.MEDICO, MON, MON.plusDays(3),
                LocalTime.of(10, 0), " cita en el IMSS "));

        assertThat(p.status()).isEqualTo(PermitStatus.PENDING);
        assertThat(p.requestedBy()).isEqualTo(employee);
        assertThat(p.grantedBy()).isNull();
        assertThat(p.endDate()).isEqualTo(MON);
        assertThat(p.days()).isEqualTo(1);
        assertThat(p.timeAt()).isEqualTo(LocalTime.of(10, 0));
        assertThat(p.notes()).isEqualTo("cita en el IMSS");
        assertThat(p.payStatus()).isEqualTo(PayStatus.PENDING_REVIEW);
    }

    @Test
    void solicitud_faltaSinFin_esDeUnDia_yCuentaHabiles() {
        assertThat(service.request(absence(MON, null)).days()).isEqualTo(1);
        assertThat(service.request(absence(MON, MON.plusDays(6))).days()).isEqualTo(5);
    }

    @Test
    void solicitud_entradaTardeSinHora_oFaltaConHora_esInvalida() {
        assertThatThrownBy(() -> service.request(request(PermitType.LATE_ARRIVAL, PermitReason.PERSONAL, MON, MON,
                null, "tráfico")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.request(request(PermitType.ABSENCE, PermitReason.PERSONAL, MON, MON,
                LocalTime.NOON, "trámite")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(permits, never()).save(any());
    }

    @Test
    void solicitud_sinObservaciones_esInvalida() {
        assertThatThrownBy(() -> service.request(request(PermitType.ABSENCE, PermitReason.PERSONAL, MON, MON, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.request(request(PermitType.ABSENCE, PermitReason.PERSONAL, MON, MON, null, "   ")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(permits, never()).save(any());
    }

    @Test
    void solicitud_deIncapacidad_noSeAdmite() {
        assertThatThrownBy(() -> service.request(request(PermitType.ABSENCE, PermitReason.INCAPACIDAD, MON, MON,
                null, "gripe")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("RR. HH.");
        verify(permits, never()).save(any());
    }

    @Test
    void solicitud_traslapadaConOtraAprobadaOPendiente_esConflicto() {
        when(permits.overlapsApprovedOrPending(tenant, employee, PermitType.ABSENCE, MON, MON)).thenReturn(true);

        assertThatThrownBy(() -> service.request(absence(MON, MON)))
                .isInstanceOf(IllegalStateException.class);
    }

    // ---- resolución, goce y cancelación ----

    @Test
    void aprobarSolicitud_quienApruebaQuedaComoOtorgante() {
        Permit pending = service.request(absence(MON, MON));
        when(permits.find(tenant, pending.id())).thenReturn(Optional.of(pending));

        Permit approved = service.resolve(new ResolveCommand(tenant, pending.id(), supervisor, true, " ok "));

        assertThat(approved.status()).isEqualTo(PermitStatus.APPROVED);
        assertThat(approved.grantedBy()).isEqualTo(supervisor);
        assertThat(approved.resolvedBy()).isEqualTo(supervisor);
        assertThat(approved.resolutionNote()).isEqualTo("ok");
        assertThat(approved.resolvedAt()).isNotNull();
    }

    @Test
    void rechazarSolicitud_noSePuedeVolverAResolverNiCancelarNiDecidirGoce() {
        Permit pending = service.request(absence(MON, MON));
        Permit rejected = pending.resolve(false, supervisor, "sin comprobante", OffsetDateTime.now());
        when(permits.find(tenant, rejected.id())).thenReturn(Optional.of(rejected));

        assertThat(rejected.status()).isEqualTo(PermitStatus.REJECTED);
        assertThat(rejected.grantedBy()).isNull();
        assertThatThrownBy(() -> service.resolve(new ResolveCommand(tenant, rejected.id(), supervisor, true, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.cancel(new CancelCommand(tenant, rejected.id(), supervisor, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.decidePay(new DecidePayCommand(tenant, rejected.id(), hr, PayStatus.WITH_PAY, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aprobarSolicitud_queSeTraslapaConUnPermisoAprobado_esConflicto() {
        Permit pending = service.request(absence(MON, MON));
        when(permits.find(tenant, pending.id())).thenReturn(Optional.of(pending));
        when(permits.overlaps(tenant, employee, PermitType.ABSENCE, MON, MON)).thenReturn(true);

        assertThatThrownBy(() -> service.resolve(new ResolveCommand(tenant, pending.id(), supervisor, true, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rrhhDecideGoce_sobreUnPermisoQueAproboOtro() {
        Permit pending = service.request(absence(MON, MON));
        Permit approved = pending.resolve(true, supervisor, null, OffsetDateTime.now());
        when(permits.find(tenant, approved.id())).thenReturn(Optional.of(approved));

        Permit decided = service.decidePay(new DecidePayCommand(tenant, approved.id(), hr, PayStatus.WITHOUT_PAY, " sin justificante "));

        assertThat(decided.payStatus()).isEqualTo(PayStatus.WITHOUT_PAY);
        assertThat(decided.payDecidedBy()).isEqualTo(hr);
        assertThat(decided.payNote()).isEqualTo("sin justificante");
        assertThat(decided.grantedBy()).isEqualTo(supervisor);
        assertThat(decided.status()).isEqualTo(PermitStatus.APPROVED);
    }

    @Test
    void decidirGoce_pendienteNoEsUnaDecision() {
        assertThatThrownBy(() -> service.decidePay(new DecidePayCommand(tenant, UUID.randomUUID(), hr, PayStatus.PENDING_REVIEW, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void permisoCancelado_noSeCancelaNiSeDecideGoce() {
        Permit cancelled = service.create(incapacity(MON, MON, null, false))
                .cancel(supervisor, "error", OffsetDateTime.now());
        when(permits.find(tenant, cancelled.id())).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> service.cancel(new CancelCommand(tenant, cancelled.id(), supervisor, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.decidePay(new DecidePayCommand(tenant, cancelled.id(), hr, PayStatus.WITH_PAY, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cancelar_guardaQuienYPorque() {
        Permit p = service.create(incapacity(MON, MON, null, false));
        when(permits.find(tenant, p.id())).thenReturn(Optional.of(p));

        Permit c = service.cancel(new CancelCommand(tenant, p.id(), supervisor, "ya no aplica"));

        assertThat(c.status()).isEqualTo(PermitStatus.CANCELLED);
        assertThat(c.cancelledBy()).isEqualTo(supervisor);
        assertThat(c.cancelNote()).isEqualTo("ya no aplica");
        assertThat(c.cancelledAt()).isNotNull();
    }
}
