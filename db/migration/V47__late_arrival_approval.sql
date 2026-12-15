-- =====================================================================
-- V47 — La entrada con retardo espera la aprobación del supervisor
--
-- Con require_late_approval (por empresa, encendido por defecto), una
-- ENTRADA tardía (RN-16) se guarda PENDING_REVIEW en lugar de ACCEPTED: no
-- cuenta como asistencia (los reportes solo cuentan ACCEPTED) y, mientras
-- siga así, el servidor rechaza cualquier otra marca de la jornada con
-- LATE_APPROVAL_PENDING. La decide el supervisor del departamento del
-- colaborador (V46) o RR. HH. al resolver la incidencia RETARDO:
--   APPROVED → la ENTRADA pasa a ACCEPTED.
--   REJECTED → la ENTRADA pasa a REJECTED con LATE_NOT_APPROVED.
-- Con un permiso de entrada tarde aprobado para ese día la ENTRADA se
-- acepta directamente, como antes.
-- =====================================================================
ALTER TABLE company_settings
    ADD COLUMN require_late_approval boolean NOT NULL DEFAULT true;

COMMENT ON COLUMN company_settings.require_late_approval IS
    'Si true, una ENTRADA con retardo queda PENDING_REVIEW hasta que el supervisor la apruebe; '
    'mientras tanto no se admiten descansos ni salida.';

ALTER TABLE attendance_records
    DROP CONSTRAINT IF EXISTS attendance_records_rejection_reason_check;

ALTER TABLE attendance_records
    ADD CONSTRAINT attendance_records_rejection_reason_check
    CHECK (rejection_reason IS NULL OR rejection_reason IN (
        'INVALID_QR','OUT_OF_GEOFENCE','LOW_GPS_ACCURACY','GPS_UNAVAILABLE',
        'OUT_OF_SCHEDULE','FRAUD_MOCK_LOCATION','FRAUD_ROOTED_DEVICE',
        'FRAUD_GPS_SPOOF_APP','REPLAY_DETECTED','INVALID_SEQUENCE','UNTRUSTED_DEVICE',
        'PHOTO_REQUIRED','BIOMETRIC_REQUIRED','EVENT_TYPE_DISABLED','SITELESS_NOT_ALLOWED',
        'INVALID_BREAK_TYPE','BREAK_ALREADY_USED','BREAK_NOT_ALLOWED_FOR_SHIFT',
        'BEACON_NOT_DETECTED','LATE_APPROVAL_PENDING','LATE_NOT_APPROVED'));
