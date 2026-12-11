-- =====================================================================
-- V41 — QR rotativo por centro y hora del evento
--
-- 1) site_qr_policies: un centro puede exigir un QR que cambia solo cada
--    N segundos, mostrado en una pantalla de la sede. Es opcional por centro:
--    sin fila (o con rotation_seconds NULL) el centro sigue con su QR fijo de
--    siempre. display_key es el secreto de la URL de la pantalla: quien lo
--    tenga puede ver el QR vigente, así que se puede regenerar.
--
-- 2) attendance_records.event_time: momento en que ocurrió la marca, cuando
--    difiere del de llegada al servidor. Solo se llena con una hora en la
--    que se puede confiar: la ventana firmada de un QR rotativo, en un
--    registro sin conexión que se sincroniza después. Los reportes de horas
--    usan COALESCE(event_time, server_time); server_time sigue siendo la hora
--    oficial de recepción y la clave de partición (ADR-003).
-- =====================================================================
CREATE TABLE site_qr_policies (
    work_site_id      uuid        PRIMARY KEY REFERENCES work_sites (id) ON DELETE CASCADE,
    tenant_id         uuid        NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    rotation_seconds  integer     CHECK (rotation_seconds IS NULL OR rotation_seconds BETWEEN 10 AND 300),
    display_key       varchar(64) UNIQUE,
    updated_at        timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_site_qr_policies_tenant ON site_qr_policies (tenant_id);

COMMENT ON TABLE site_qr_policies IS
    'Política de QR por centro. Sin fila o rotation_seconds NULL = QR fijo (comportamiento histórico).';
COMMENT ON COLUMN site_qr_policies.rotation_seconds IS
    'Cada cuántos segundos cambia el QR de la pantalla. NULL = QR fijo.';
COMMENT ON COLUMN site_qr_policies.display_key IS
    'Secreto de la URL pública de la pantalla del QR. Regenerarlo invalida la URL anterior.';

ALTER TABLE attendance_records ADD COLUMN event_time timestamptz;

COMMENT ON COLUMN attendance_records.event_time IS
    'Momento del evento cuando no coincide con server_time (registro sin conexión respaldado por la '
    'ventana firmada de un QR rotativo). NULL = el evento ocurrió en server_time.';
