-- =====================================================================
-- V42 — Beacons Bluetooth por centro
--
-- Un centro puede exigir que el celular detecte uno de sus beacons al
-- registrar. Es opcional: sin fila en site_beacon_policies (o con
-- required = false) el centro registra como siempre.
--
-- Formato: Eddystone-UID (namespace de 10 bytes + instancia de 6 bytes, en
-- hexadecimal). Se eligió sobre iBeacon porque Android y iOS lo leen por
-- Bluetooth sin permisos de ubicación especiales en iOS; la mayoría de los
-- beacons comerciales lo emiten.
--
-- Los IDs de un beacon comercial se pueden copiar: es una capa más junto a
-- geocerca, QR y selfie, no una prueba por sí sola.
-- =====================================================================
CREATE TABLE site_beacon_policies (
    work_site_id  uuid        PRIMARY KEY REFERENCES work_sites (id) ON DELETE CASCADE,
    tenant_id     uuid        NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    required      boolean     NOT NULL DEFAULT false,
    updated_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE site_beacons (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     uuid         NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    work_site_id  uuid         NOT NULL REFERENCES work_sites (id) ON DELETE CASCADE,
    namespace_id  char(20)     NOT NULL CHECK (namespace_id ~ '^[0-9a-f]{20}$'),
    instance_id   char(12)     NOT NULL CHECK (instance_id ~ '^[0-9a-f]{12}$'),
    label         varchar(100),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_site_beacons UNIQUE (work_site_id, namespace_id, instance_id)
);

CREATE INDEX ix_site_beacons_site ON site_beacons (tenant_id, work_site_id);

COMMENT ON TABLE site_beacon_policies IS
    'Exigencia de beacon por centro. Sin fila o required = false: el centro no exige beacon.';
COMMENT ON TABLE site_beacons IS
    'Beacons Eddystone-UID instalados en el centro (namespace e instancia en hex minúscula).';

-- Nuevo motivo de rechazo: el centro exige beacon y el celular no detectó ninguno suyo.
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
        'BEACON_NOT_DETECTED'));
