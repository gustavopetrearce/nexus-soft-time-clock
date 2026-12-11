package com.condor.nexussoft.timeclock.attendance.infrastructure.integration;

import com.condor.nexussoft.timeclock.attendance.domain.port.out.QrValidationPort;
import com.condor.nexussoft.timeclock.geofencing.domain.QrPayload;
import com.condor.nexussoft.timeclock.geofencing.domain.port.in.GeofencingUseCase;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Puente hacia el BC Geofencing para verificar el QR firmado (RN-25). */
@Component
public class QrValidationAdapter implements QrValidationPort {

    private final GeofencingUseCase geofencing;

    public QrValidationAdapter(GeofencingUseCase geofencing) {
        this.geofencing = geofencing;
    }

    @Override
    public QrCheck verify(String qrToken) {
        Optional<QrPayload> decoded = geofencing.decodeQr(qrToken);
        if (decoded.isEmpty()) {
            return QrCheck.invalid();
        }
        QrPayload p = decoded.get();
        try {
            geofencing.verifyQr(qrToken);
            return check(p, true, false);
        } catch (DomainException e) {
            // Ambos casos son INVALID_QR para el núcleo; se distinguen solo para dejar traza de que
            // el QR estaba caducado, que es el fallo típico de un lote offline. El caducado conserva
            // su contenido: un QR rotativo caducado sigue fechando un registro sin conexión.
            return "QR_EXPIRED".equals(e.getCode()) ? check(p, false, true) : QrCheck.invalid();
        }
    }

    @Override
    public boolean siteRequiresRotatingQr(UUID tenantId, UUID workSiteId) {
        return geofencing.requiresRotatingQr(tenantId, workSiteId);
    }

    private static QrCheck check(QrPayload p, boolean valid, boolean expired) {
        return new QrCheck(valid, expired, p.tenantId(), p.workSiteId(), p.nonce(),
                p.issuedAt().orElse(null), p.isRotating() ? p.expiresAt() : null);
    }
}
