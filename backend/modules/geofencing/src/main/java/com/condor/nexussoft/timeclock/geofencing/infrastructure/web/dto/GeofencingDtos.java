package com.condor.nexussoft.timeclock.geofencing.infrastructure.web.dto;

import com.condor.nexussoft.timeclock.geofencing.domain.Geofence;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteQrPolicy;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.GeofencingUseCase;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.UUID;

public final class GeofencingDtos {

    private GeofencingDtos() {
    }

    public record GeofenceRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
            @NotNull @Positive Double radiusM) {
    }

    public record GeofenceResponse(UUID workSiteId, double latitude, double longitude,
                                   double radiusM, boolean active) {
        public static GeofenceResponse from(Geofence g) {
            return new GeofenceResponse(g.workSiteId(), g.center().latitude(), g.center().longitude(),
                    g.radiusM(), g.active());
        }
    }

    /**
     * Vigencia del QR: por minutos (hasta 1440 = 24h) o por fecha exacta de expiración
     * (para QR de días/semanas/meses). Si se envían ambos, {@code expiresAt} tiene prioridad.
     * Si no se envía ninguno, aplica la duración por defecto configurada.
     */
    public record QrRequest(@Min(1) @Max(1440) Integer ttlMinutes, Instant expiresAt) {
    }

    public record QrResponse(String token, Instant expiresAt) {
        public static QrResponse from(GeofencingUseCase.GeneratedQr qr) {
            return new QrResponse(qr.token(), qr.expiresAt());
        }
    }

    /** {@code rotationSeconds} nulo vuelve el centro a QR fijo; si no, entre 10 y 300 segundos. */
    public record QrPolicyRequest(@Min(10) @Max(300) Integer rotationSeconds) {
    }

    /**
     * Política de QR del centro. {@code displayKey} solo se entrega a quien administra el centro: con
     * ella se arma la URL de la pantalla que muestra el QR vigente.
     */
    public record QrPolicyResponse(UUID workSiteId, String mode, Integer rotationSeconds, String displayKey) {
        public static QrPolicyResponse from(SiteQrPolicy p) {
            return new QrPolicyResponse(p.workSiteId(), p.isRotating() ? "ROTATING" : "STATIC",
                    p.rotationSeconds(), p.displayKey());
        }
    }

    public record LiveQrResponse(String token, Instant expiresAt, Instant refreshAt, int rotationSeconds,
                                 UUID workSiteId, String workSiteName, Instant serverTime) {
        public static LiveQrResponse from(GeofencingUseCase.LiveQr qr, Instant serverTime) {
            return new LiveQrResponse(qr.token(), qr.expiresAt(), qr.refreshAt(), qr.rotationSeconds(),
                    qr.workSiteId(), qr.workSiteName(), serverTime);
        }
    }
}
