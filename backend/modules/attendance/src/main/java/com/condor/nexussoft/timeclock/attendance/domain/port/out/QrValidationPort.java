package com.condor.nexussoft.timeclock.attendance.domain.port.out;

import java.time.Instant;
import java.util.UUID;

/** Verifica el QR firmado del centro (delegado al BC Geofencing). */
public interface QrValidationPort {

    /**
     * Resultado de verificar el QR. {@code valid}: firma correcta y dentro de vigencia;
     * {@code expired}: firma correcta pero fuera de vigencia. {@code issuedAt} solo viene en un QR
     * rotativo (V41): es el inicio de su ventana, firmado por el servidor, y con
     * {@code expiresAt} acota cuándo pudo escanearse.
     */
    record QrCheck(boolean valid, boolean expired, UUID tenantId, UUID workSiteId, String nonce,
                   Instant issuedAt, Instant expiresAt) {

        public QrCheck(boolean valid, boolean expired, UUID tenantId, UUID workSiteId, String nonce) {
            this(valid, expired, tenantId, workSiteId, nonce, null, null);
        }

        /** Firma inválida, alterada o token ilegible. */
        public static QrCheck invalid() {
            return new QrCheck(false, false, null, null, null);
        }

        /** Firma correcta pero fuera de vigencia: mismo rechazo, distinta causa a efectos de traza. */
        public static QrCheck expiredToken() {
            return new QrCheck(false, true, null, null, null);
        }

        /** ¿Es un QR rotativo con ventana firmada? */
        public boolean rotating() {
            return issuedAt != null && expiresAt != null;
        }

        /** Firma correcta, esté o no vigente. */
        public boolean authentic() {
            return valid || expired;
        }
    }

    QrCheck verify(String qrToken);

    /** ¿El centro exige QR rotativo (V41)? Un QR fijo se rechaza entonces aunque su firma sea buena. */
    default boolean siteRequiresRotatingQr(UUID tenantId, UUID workSiteId) {
        return false;
    }
}
