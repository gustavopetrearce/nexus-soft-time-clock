package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.application.LateArrivalGate.Outcome;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceEventType;
import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator.LastEvent;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.AttendanceRepositoryPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.CompanyPolicyPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.CompanyPolicyPort.LateArrivalMode;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.LatePermitPort;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LateArrivalGateTest {

    private static final Instant AT = Instant.parse("2026-12-14T14:25:00Z");
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID site = UUID.randomUUID();
    private final UUID shift = UUID.randomUUID();

    private final CompanyPolicyPort policy = mock(CompanyPolicyPort.class);
    private final LatePermitPort permits = mock(LatePermitPort.class);
    private final AttendanceRepositoryPort attendance = mock(AttendanceRepositoryPort.class);
    private final LateArrivalGate gate = new LateArrivalGate(policy, permits, attendance);

    private void mode(LateArrivalMode mode) {
        when(policy.find(tenant)).thenReturn(new CompanyPolicyPort.CompanyPolicy(null, false, false, 16, false, mode));
    }

    private Outcome decide(int lateMinutes) {
        return gate.decide(tenant, user, site, AT, Optional.empty(), shift, lateMinutes);
    }

    @Test
    void sinRetardo_entraSiempre() {
        mode(LateArrivalMode.BLOCK);
        assertThat(decide(0)).isEqualTo(Outcome.ACCEPT);
    }

    @Test
    void modoAllow_quedaComoRetardo() {
        mode(LateArrivalMode.ALLOW);
        assertThat(decide(15)).isEqualTo(Outcome.ACCEPT);
    }

    @Test
    void modoBlock_noEntraSinPermiso_peroConPermisoSi() {
        mode(LateArrivalMode.BLOCK);
        assertThat(decide(15)).isEqualTo(Outcome.REJECT_NOT_ALLOWED);

        when(permits.hasApprovedLateArrival(tenant, user, site, AT)).thenReturn(true);
        assertThat(decide(15)).isEqualTo(Outcome.ACCEPT);
    }

    @Test
    void modoApproval_esperaAlSupervisor() {
        mode(LateArrivalMode.APPROVAL);
        assertThat(decide(15)).isEqualTo(Outcome.PENDING);
    }

    @Test
    void modoApproval_siYaLeRechazaronHoy_noVuelveAEntrar() {
        mode(LateArrivalMode.APPROVAL);
        // "Hoy" = desde una hora antes del límite de tolerancia de este turno.
        Instant since = AT.minus(Duration.ofMinutes(15 + 60));
        when(attendance.hasRejectedLateEntry(tenant, user, shift, since)).thenReturn(true);

        assertThat(decide(15)).isEqualTo(Outcome.REJECT_DAY_BLOCKED);
    }

    @Test
    void reingresoAlMismoTurno_noEsRetardo() {
        mode(LateArrivalMode.BLOCK);
        LastEvent salida = new LastEvent(AttendanceEventType.SALIDA, site, null, false, shift,
                AT.minus(Duration.ofMinutes(30)));

        assertThat(gate.decide(tenant, user, site, AT, Optional.of(salida), shift, 200)).isEqualTo(Outcome.ACCEPT);
        verify(attendance, never()).hasRejectedLateEntry(any(), any(), eq(shift), any());
    }
}
