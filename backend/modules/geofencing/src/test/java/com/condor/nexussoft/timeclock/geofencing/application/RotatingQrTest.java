package com.condor.nexussoft.timeclock.geofencing.application;

import com.condor.nexussoft.timeclock.geofencing.domain.QrPayload;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteQrPolicy;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.GeofencingUseCase.LiveQr;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.GeofenceRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteQrPolicyRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteQrTokenRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.WorkSiteDirectoryPort;
import com.condor.nexussoft.timeclock.geofencing.infrastructure.security.HmacQrTokenSigner;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** QR rotativo por centro (V41): ventanas, compatibilidad del formato y política opcional. */
class RotatingQrTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID site = UUID.randomUUID();
    private final HmacQrTokenSigner signer = new HmacQrTokenSigner("secreto-de-prueba");
    private final SiteQrPolicyRepositoryPort policies = mock(SiteQrPolicyRepositoryPort.class);
    private final WorkSiteDirectoryPort workSites = mock(WorkSiteDirectoryPort.class);

    private GeofencingService serviceAt(String instant) {
        Clock clock = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
        return new GeofencingService(mock(GeofenceRepositoryPort.class), mock(SiteQrTokenRepositoryPort.class),
                signer, workSites, policies, clock, 120, 366);
    }

    private void rotatingPolicy(int seconds) {
        when(policies.findByDisplayKey("clave"))
                .thenReturn(Optional.of(new SiteQrPolicy(site, tenant, seconds, "clave")));
        when(workSites.name(tenant, site)).thenReturn(Optional.of("Planta Norte"));
    }

    @Test
    void laPantallaMuestraElMismoCodigoDuranteLaVentana_yCambiaAlTerminar() {
        rotatingPolicy(30);

        LiveQr a = serviceAt("2026-12-11T15:00:01Z").liveQr("clave");
        LiveQr b = serviceAt("2026-12-11T15:00:29Z").liveQr("clave");
        LiveQr c = serviceAt("2026-12-11T15:00:30Z").liveQr("clave");

        assertThat(a.token()).isEqualTo(b.token());
        assertThat(c.token()).isNotEqualTo(a.token());
        assertThat(a.refreshAt()).isEqualTo(Instant.parse("2026-12-11T15:00:30Z"));
        // Una rotación de gracia para quien escanea en el último segundo.
        assertThat(a.expiresAt()).isEqualTo(Instant.parse("2026-12-11T15:01:00Z"));
        assertThat(a.workSiteName()).isEqualTo("Planta Norte");
    }

    @Test
    void elTokenRotativoLlevaSuVentanaFirmada() {
        rotatingPolicy(30);
        LiveQr live = serviceAt("2026-12-11T15:00:10Z").liveQr("clave");

        QrPayload payload = signer.verify(live.token()).orElseThrow();

        assertThat(payload.isRotating()).isTrue();
        assertThat(payload.issuedAt()).contains(Instant.parse("2026-12-11T15:00:00Z"));
        assertThat(payload.workSiteId()).isEqualTo(site);
        assertThat(payload.tenantId()).isEqualTo(tenant);
    }

    /** Las apps instaladas solo aceptan cuerpos de cuatro campos con el centro en el segundo. */
    @Test
    void elTokenRotativoConservaElFormatoQueLeeLaAppInstalada() {
        rotatingPolicy(30);
        String token = serviceAt("2026-12-11T15:00:10Z").liveQr("clave").token();

        String body = new String(Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.'))),
                StandardCharsets.UTF_8);
        String[] parts = body.split("\\|", -1);

        assertThat(parts).hasSize(4);
        assertThat(parts[1]).isEqualTo(site.toString());
    }

    @Test
    void elQrFijoNoEsRotativo() {
        QrPayload fixed = new QrPayload(tenant, site, "AbC-123_xyz", Instant.now());
        assertThat(fixed.isRotating()).isFalse();
        assertThat(fixed.issuedAt()).isEmpty();
    }

    @Test
    void unCentroSinRotacionNoTienePantalla() {
        when(policies.findByDisplayKey("clave"))
                .thenReturn(Optional.of(new SiteQrPolicy(site, tenant, null, "clave")));

        assertThatThrownBy(() -> serviceAt("2026-12-11T15:00:00Z").liveQr("clave"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void unaClaveDesconocidaNoMuestraNada() {
        when(policies.findByDisplayKey("otra")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt("2026-12-11T15:00:00Z").liveQr("otra"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void porDefectoElCentroUsaQrFijo() {
        when(workSites.belongsToTenant(tenant, site)).thenReturn(true);
        when(policies.find(tenant, site)).thenReturn(Optional.empty());

        SiteQrPolicy policy = serviceAt("2026-12-11T15:00:00Z").getQrPolicy(tenant, site);

        assertThat(policy.isRotating()).isFalse();
        assertThat(serviceAt("2026-12-11T15:00:00Z").requiresRotatingQr(tenant, site)).isFalse();
    }

    @Test
    void activarLaRotacionGeneraLaClaveDeLaPantalla() {
        when(workSites.belongsToTenant(tenant, site)).thenReturn(true);
        when(policies.find(tenant, site)).thenReturn(Optional.empty());
        when(policies.save(any())).thenAnswer(i -> i.getArgument(0));

        SiteQrPolicy policy = serviceAt("2026-12-11T15:00:00Z").updateQrPolicy(tenant, site, 30);

        assertThat(policy.rotationSeconds()).isEqualTo(30);
        assertThat(policy.displayKey()).isNotBlank();
    }

    @Test
    void unaRotacionFueraDeRangoSeRechaza() {
        when(workSites.belongsToTenant(tenant, site)).thenReturn(true);

        assertThatThrownBy(() -> serviceAt("2026-12-11T15:00:00Z").updateQrPolicy(tenant, site, 5))
                .isInstanceOf(DomainException.class);
        verify(policies, never()).save(any());
    }

    @Test
    void laPoliticaDeOtroTenantNoSeToca() {
        when(workSites.belongsToTenant(tenant, site)).thenReturn(false);

        assertThatThrownBy(() -> serviceAt("2026-12-11T15:00:00Z").updateQrPolicy(tenant, site, 30))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(policies, never()).save(any());
    }
}
