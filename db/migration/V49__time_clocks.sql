-- =====================================================================
-- V49 · Relojes checadores físicos (ZKTeco ADMS)
-- El reloj se identifica solo por su número de serie (el protocolo no lleva
-- contraseña): por eso el número es único entre TODAS las empresas y solo se
-- aceptan marcas de relojes dados de alta y activos, opcionalmente desde IPs fijas.
-- =====================================================================
CREATE TABLE time_clocks (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     uuid         NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    serial_number varchar(64)  NOT NULL,
    name          varchar(120) NOT NULL,
    work_site_id  uuid         NOT NULL REFERENCES work_sites (id),
    allowed_ips   text[],                       -- NULL o vacío = cualquier IP
    active        boolean      NOT NULL DEFAULT true,
    last_seen_at  timestamptz,
    last_ip       varchar(45),
    created_at    timestamptz  NOT NULL DEFAULT now()
);

-- Búsqueda por serie en cada petición del reloj.
CREATE UNIQUE INDEX uq_time_clocks_serial ON time_clocks (upper(serial_number));
CREATE INDEX ix_time_clocks_tenant ON time_clocks (tenant_id);
