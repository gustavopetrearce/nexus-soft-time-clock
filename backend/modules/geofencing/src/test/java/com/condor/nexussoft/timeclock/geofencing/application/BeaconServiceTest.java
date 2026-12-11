package com.condor.nexussoft.timeclock.geofencing.application;

import com.condor.nexussoft.timeclock.geofencing.domain.SiteBeacon;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.BeaconUseCase.DetectedBeacon;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.BeaconUseCase.Verdict;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteBeaconRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.WorkSiteDirectoryPort;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Beacons Bluetooth por centro (V42): opcional, validación de IDs y veredicto al registrar. */
class BeaconServiceTest {

    private static final String NS = "edd1ebeac04e5defa017";
    private static final String INST = "0123456789ab";

    private final UUID tenant = UUID.randomUUID();
    private final UUID site = UUID.randomUUID();
    private final SiteBeaconRepositoryPort repo = mock(SiteBeaconRepositoryPort.class);
    private final WorkSiteDirectoryPort workSites = mock(WorkSiteDirectoryPort.class);
    private final BeaconService service = new BeaconService(repo, workSites);

    private final SiteBeacon installed = new SiteBeacon(UUID.randomUUID(), tenant, site, NS, INST, "Entrada");

    @BeforeEach
    void setUp() {
        when(workSites.belongsToTenant(tenant, site)).thenReturn(true);
    }

    @Test
    void unCentroSinExigenciaNoPideBeacon() {
        when(repo.isRequired(tenant, site)).thenReturn(false);
        assertThat(service.check(tenant, site, List.of())).isEqualTo(Verdict.NOT_REQUIRED);
    }

    @Test
    void sinCentroNuncaSePideBeacon() {
        assertThat(service.check(tenant, null, List.of())).isEqualTo(Verdict.NOT_REQUIRED);
    }

    @Test
    void conExigencia_unBeaconDelCentroAprueba_aunqueVengaEnOtroFormato() {
        when(repo.isRequired(tenant, site)).thenReturn(true);
        when(repo.findBySite(tenant, site)).thenReturn(List.of(installed));

        Verdict v = service.check(tenant, site,
                List.of(new DetectedBeacon("0xEDD1EBEAC04E5DEFA017", "01:23:45:67:89:AB", -70)));

        assertThat(v).isEqualTo(Verdict.DETECTED);
    }

    @Test
    void conExigencia_unBeaconAjenoNoAprueba() {
        when(repo.isRequired(tenant, site)).thenReturn(true);
        when(repo.findBySite(tenant, site)).thenReturn(List.of(installed));

        Verdict v = service.check(tenant, site, List.of(new DetectedBeacon(NS, "ffffffffffff", -50)));

        assertThat(v).isEqualTo(Verdict.NOT_DETECTED);
    }

    @Test
    void conExigencia_sinNadaDetectadoNoAprueba() {
        when(repo.isRequired(tenant, site)).thenReturn(true);
        assertThat(service.check(tenant, site, null)).isEqualTo(Verdict.NOT_DETECTED);
    }

    @Test
    void noSePuedeExigirBeaconSinTenerAlguno() {
        when(repo.findBySite(tenant, site)).thenReturn(List.of());

        assertThatThrownBy(() -> service.setRequired(tenant, site, true)).isInstanceOf(DomainException.class);
        verify(repo, never()).setRequired(any(), any(), any(Boolean.class));
    }

    @Test
    void altaNormalizaLosIds() {
        when(repo.findBySite(tenant, site)).thenReturn(List.of());
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));

        SiteBeacon b = service.addBeacon(tenant, site, "EDD1-EBEA-C04E-5DEF-A017", "0123 4567 89AB", " Entrada ");

        assertThat(b.namespaceId()).isEqualTo(NS);
        assertThat(b.instanceId()).isEqualTo(INST);
        assertThat(b.label()).isEqualTo("Entrada");
    }

    @Test
    void altaConIdsInvalidosSeRechaza() {
        assertThatThrownBy(() -> service.addBeacon(tenant, site, "xyz", INST, null))
                .isInstanceOf(DomainException.class);
        verify(repo, never()).save(any());
    }

    @Test
    void noSeQuitaElUltimoBeaconMientrasSeExija() {
        when(repo.findById(tenant, installed.id())).thenReturn(java.util.Optional.of(installed));
        when(repo.isRequired(tenant, site)).thenReturn(true);
        when(repo.findBySite(tenant, site)).thenReturn(List.of(installed));

        assertThatThrownBy(() -> service.removeBeacon(tenant, site, installed.id()))
                .isInstanceOf(DomainException.class);
        verify(repo, never()).delete(any(), any());
    }

    @Test
    void unCentroDeOtroTenantNoSeConfigura() {
        UUID ajeno = UUID.randomUUID();
        when(workSites.belongsToTenant(tenant, ajeno)).thenReturn(false);

        assertThatThrownBy(() -> service.settings(tenant, ajeno)).isInstanceOf(ResourceNotFoundException.class);
    }
}
