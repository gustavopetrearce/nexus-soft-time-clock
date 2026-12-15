-- =====================================================================
-- V49 · Relojes checadores físicos (Hikvision ISAPI, envío de eventos)
-- El reloj manda cada reconocimiento a una URL con una clave secreta propia
-- (no inicia sesión). Se guarda solo el SHA-256 de la clave; las IPs
-- permitidas son una defensa adicional opcional.
-- =====================================================================
CREATE TABLE time_clocks (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     uuid         NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    name          varchar(120) NOT NULL,
    work_site_id  uuid         NOT NULL REFERENCES work_sites (id),
    token_hash    char(64)     NOT NULL,          -- SHA-256 hex de la clave de la URL
    allowed_ips   text[],                         -- NULL o vacío = cualquier IP
    active        boolean      NOT NULL DEFAULT true,
    last_seen_at  timestamptz,
    last_ip       varchar(45),
    created_at    timestamptz  NOT NULL DEFAULT now()
);

-- Búsqueda por clave en cada evento del reloj.
CREATE UNIQUE INDEX uq_time_clocks_token ON time_clocks (token_hash);
CREATE INDEX ix_time_clocks_tenant ON time_clocks (tenant_id);
