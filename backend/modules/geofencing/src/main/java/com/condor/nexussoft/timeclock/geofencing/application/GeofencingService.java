package com.condor.nexussoft.timeclock.geofencing.application;

import com.condor.nexussoft.timeclock.geofencing.domain.Geofence;
import com.condor.nexussoft.timeclock.geofencing.domain.GeoPoint;
import com.condor.nexussoft.timeclock.geofencing.domain.QrPayload;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteQrPolicy;
import com.condor.nexussoft.timeclock.geofencing.domain.SiteQrToken;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.GeofencingUseCase;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.GeofenceRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.QrTokenSignerPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteQrPolicyRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.SiteQrTokenRepositoryPort;
import com.condor.nexussoft.timeclock.geofencing.domain.port.out.WorkSiteDirectoryPort;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
public class GeofencingService implements GeofencingUseCase {

    private static final String KEY_ID = "v1";

    private final GeofenceRepositoryPort geofences;
    private final SiteQrTokenRepositoryPort qrTokens;
    private final QrTokenSignerPort signer;
    private final WorkSiteDirectoryPort workSites;
    private final SiteQrPolicyRepositoryPort qrPolicies;
    private final Clock clock;
    private final long qrTtlSeconds;
    private final long qrMaxFarExpiryDays;
    private final SecureRandom random = new SecureRandom();

    public GeofencingService(GeofenceRepositoryPort geofences, SiteQrTokenRepositoryPort qrTokens,
                             QrTokenSignerPort signer, WorkSiteDirectoryPort workSites,
                             SiteQrPolicyRepositoryPort qrPolicies, Clock clock,
                             @Value("${security.qr.ttl-seconds:120}") long qrTtlSeconds,
                             @Value("${security.qr.max-far-expiry-days:366}") long qrMaxFarExpiryDays) {
        this.geofences = geofences;
        this.qrTokens = qrTokens;
        this.signer = signer;
        this.workSites = workSites;
        this.qrPolicies = qrPolicies;
        this.clock = clock;
        this.qrTtlSeconds = qrTtlSeconds;
        this.qrMaxFarExpiryDays = qrMaxFarExpiryDays;
    }

    @Override
    @Transactional
    public Geofence upsertGeofence(UUID tenantId, UUID workSiteId, double lat, double lng, double radiusM) {
        requireWorkSite(tenantId, workSiteId);
        GeoPoint center = new GeoPoint(lat, lng);
        return geofences.findActiveByWorkSite(workSiteId, tenantId)
                .map(existing -> {
                    existing.redefine(center, radiusM);
                    return geofences.update(existing);
                })
                .orElseGet(() -> geofences.save(Geofence.createCircle(tenantId, workSiteId, center, radiusM)));
    }

    @Override
    @Transactional(readOnly = true)
    public Geofence getGeofence(UUID tenantId, UUID workSiteId) {
        return findGeofence(tenantId, workSiteId)
                .orElseThrow(() -> new ResourceNotFoundException("Geocerca del centro", workSiteId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Geofence> findGeofence(UUID tenantId, UUID workSiteId) {
        return geofences.findActiveByWorkSite(workSiteId, tenantId);
    }

    @Override
    @Transactional
    public GeneratedQr generateQr(UUID tenantId, UUID workSiteId, Integer ttlMinutes, Instant expiresAtOverride) {
        requireWorkSite(tenantId, workSiteId);
        return issue(tenantId, workSiteId, ttlMinutes, expiresAtOverride);
    }

    @Override
    @Transactional
    public GeneratedQr generateCompanyQr(UUID tenantId, Integer ttlMinutes, Instant expiresAtOverride) {
        return issue(tenantId, null, ttlMinutes, expiresAtOverride);
    }

    private void requireWorkSite(UUID tenantId, UUID workSiteId) {
        if (!workSites.belongsToTenant(tenantId, workSiteId)) {
            throw new ResourceNotFoundException("Centro de trabajo", workSiteId);
        }
    }

    /** Emisión común: {@code workSiteId} nulo produce el QR de empresa. */
    private GeneratedQr issue(UUID tenantId, UUID workSiteId, Integer ttlMinutes, Instant expiresAtOverride) {
        Instant now = clock.instant();
        Instant expiresAt = resolveExpiry(now, ttlMinutes, expiresAtOverride);
        String nonce = newNonce();

        if (workSiteId == null) {
            qrTokens.deactivateActiveForCompany(tenantId);
        } else {
            qrTokens.deactivateActiveForSite(workSiteId, tenantId);
        }
        qrTokens.save(SiteQrToken.issue(tenantId, workSiteId, nonce, KEY_ID, now, expiresAt));

        String token = signer.sign(new QrPayload(tenantId, workSiteId, nonce, expiresAt));
        return new GeneratedQr(token, expiresAt);
    }

    private Instant resolveExpiry(Instant now, Integer ttlMinutes, Instant expiresAtOverride) {
        if (expiresAtOverride == null) {
            long ttlSeconds = ttlMinutes != null ? ttlMinutes * 60L : qrTtlSeconds;
            return now.plusSeconds(ttlSeconds);
        }
        if (!expiresAtOverride.isAfter(now)) {
            throw new DomainException("INVALID_QR_EXPIRY", "La fecha de expiración debe ser futura");
        }
        if (expiresAtOverride.isAfter(now.plus(Duration.ofDays(qrMaxFarExpiryDays)))) {
            throw new DomainException("INVALID_QR_EXPIRY",
                    "La fecha de expiración no puede superar " + qrMaxFarExpiryDays + " días");
        }
        return expiresAtOverride;
    }

    // Deliberadamente SIN @Transactional: lanza DomainException y se invoca desde la transacción
    // del registro de asistencia. Si fuera transaccional, el interceptor marcaría esa transacción
    // compartida como rollback-only antes de que QrValidationAdapter capturase la excepción, y el
    // commit acabaría en UnexpectedRollbackException.
    @Override
    public QrPayload verifyQr(String token) {
        QrPayload payload = signer.verify(token)
                .orElseThrow(() -> new DomainException("INVALID_QR", "QR inválido o alterado"));
        if (payload.expiresAt().isBefore(clock.instant())) {
            // Código propio: para quien registra asistencia, un QR caducado y uno falsificado
            // acaban en el mismo rechazo, pero solo el primero se resuelve renovando el cartel.
            throw new DomainException("QR_EXPIRED", "QR expirado");
        }
        // El QR de empresa se comprueba además contra el registro de emisiones: al no estar
        // respaldado por una geocerca, la firma y la vigencia no bastan y su rotación tiene que
        // dejar inservible al anterior. El QR de centro conserva su comportamiento histórico.
        if (payload.isCompanyWide() && !qrTokens.isActiveCompanyToken(payload.tenantId(), payload.nonce())) {
            throw new DomainException("INVALID_QR", "QR de empresa revocado o desconocido");
        }
        return payload;
    }

    @Override
    public Optional<QrPayload> decodeQr(String token) {
        return token == null ? Optional.empty() : signer.verify(token);
    }

    // --- QR rotativo (V41) ---

    @Override
    @Transactional(readOnly = true)
    public SiteQrPolicy getQrPolicy(UUID tenantId, UUID workSiteId) {
        requireWorkSite(tenantId, workSiteId);
        return qrPolicies.find(tenantId, workSiteId).orElse(SiteQrPolicy.staticFor(tenantId, workSiteId));
    }

    @Override
    @Transactional
    public SiteQrPolicy updateQrPolicy(UUID tenantId, UUID workSiteId, Integer rotationSeconds) {
        requireWorkSite(tenantId, workSiteId);
        if (rotationSeconds != null && (rotationSeconds < SiteQrPolicy.MIN_ROTATION_SECONDS
                || rotationSeconds > SiteQrPolicy.MAX_ROTATION_SECONDS)) {
            throw new DomainException("INVALID_QR_ROTATION", "La rotación del QR debe estar entre "
                    + SiteQrPolicy.MIN_ROTATION_SECONDS + " y " + SiteQrPolicy.MAX_ROTATION_SECONDS + " segundos");
        }
        Optional<SiteQrPolicy> current = qrPolicies.find(tenantId, workSiteId);
        String key = current.map(SiteQrPolicy::displayKey).orElse(null);
        if (rotationSeconds != null && key == null) {
            key = newDisplayKey();
        }
        return qrPolicies.save(new SiteQrPolicy(workSiteId, tenantId, rotationSeconds, key));
    }

    @Override
    @Transactional
    public SiteQrPolicy regenerateDisplayKey(UUID tenantId, UUID workSiteId) {
        requireWorkSite(tenantId, workSiteId);
        Integer rotation = qrPolicies.find(tenantId, workSiteId).map(SiteQrPolicy::rotationSeconds).orElse(null);
        return qrPolicies.save(new SiteQrPolicy(workSiteId, tenantId, rotation, newDisplayKey()));
    }

    @Override
    @Transactional(readOnly = true)
    public LiveQr liveQr(String displayKey) {
        SiteQrPolicy policy = qrPolicies.findByDisplayKey(displayKey)
                .filter(SiteQrPolicy::isRotating)
                .orElseThrow(() -> new ResourceNotFoundException("Pantalla de QR", displayKey));
        int seconds = policy.rotationSeconds();
        long nowEpoch = clock.instant().getEpochSecond();
        // Ventanas alineadas al reloj: todas las pantallas de un centro muestran el mismo código.
        Instant windowStart = Instant.ofEpochSecond(nowEpoch - Math.floorMod(nowEpoch, seconds));
        Instant refreshAt = windowStart.plusSeconds(seconds);
        // Una rotación de gracia: quien escanea en el último segundo aún llega a enviar.
        Instant expiresAt = windowStart.plusSeconds(2L * seconds);
        String token = signer.sign(new QrPayload(policy.tenantId(), policy.workSiteId(),
                QrPayload.rotatingNonce(windowStart, seconds), expiresAt));
        String name = workSites.name(policy.tenantId(), policy.workSiteId()).orElse(null);
        return new LiveQr(token, expiresAt, refreshAt, seconds, policy.workSiteId(), name);
    }

    // Sin @Transactional por el mismo motivo que verifyQr: participa del registro de asistencia.
    @Override
    public boolean requiresRotatingQr(UUID tenantId, UUID workSiteId) {
        return workSiteId != null
                && qrPolicies.find(tenantId, workSiteId).map(SiteQrPolicy::isRotating).orElse(false);
    }

    private String newDisplayKey() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String newNonce() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
