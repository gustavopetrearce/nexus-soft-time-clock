-- =====================================================================
-- V50 — Qué pasa con una entrada después de la tolerancia, por empresa
--
-- Sustituye el interruptor require_late_approval (V47) por tres modos:
--   ALLOW    → la ENTRADA se acepta y queda como retardo (antes: false).
--   APPROVAL → queda PENDING_REVIEW hasta que el supervisor decida (antes:
--              true). Si la rechaza, ese día ya no se acepta otra ENTRADA a
--              ese turno (LATE_DAY_BLOCKED).
--   BLOCK    → se rechaza con LATE_NOT_ALLOWED.
-- En los tres, un permiso de entrada tarde aprobado para ese día deja
-- entrar normalmente.
-- =====================================================================
ALTER TABLE company_settings
    ADD COLUMN late_arrival_mode varchar(10) NOT NULL DEFAULT 'APPROVAL'
        CHECK (late_arrival_mode IN ('ALLOW', 'APPROVAL', 'BLOCK'));

UPDATE company_settings SET late_arrival_mode = 'ALLOW' WHERE require_late_approval = false;

ALTER TABLE company_settings DROP COLUMN require_late_approval;

COMMENT ON COLUMN company_settings.late_arrival_mode IS
    'ENTRADA después de la tolerancia: ALLOW (retardo), APPROVAL (espera al supervisor; si la rechaza '
    'no vuelve a entrar ese día) o BLOCK (rechazada salvo permiso de entrada tarde aprobado).';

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
        'BEACON_NOT_DETECTED','LATE_APPROVAL_PENDING','LATE_NOT_APPROVED',
        'LATE_NOT_ALLOWED','LATE_DAY_BLOCKED'));
