-- =====================================================================
-- V43 — Reglas de tiempo extra por empresa y por centro de trabajo
--
-- Hasta ahora cualquier minuto trabajado por encima de la jornada neta del
-- turno contaba como extra: quien salía 15 min tarde cinco días acumulaba
-- 1 h 15 min de "extras" que en realidad eran picos de salida. Cada empresa
-- elige ahora qué reglas aplica, y cada centro puede tener las suyas o
-- heredar las de la empresa. Sin fila, todo apagado: el cálculo de siempre.
--
-- Los reportes conservan el tiempo fuera de horario real junto al extra
-- pagable, así que nada se pierde al aplicar las reglas.
-- =====================================================================

CREATE TABLE overtime_policies (
    id                     uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id              uuid        NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    -- NULL = política de la empresa; con valor = la propia de ese centro.
    work_site_id           uuid        REFERENCES work_sites (id) ON DELETE CASCADE,
    -- Se descuentan los primeros N minutos de extra de cada jornada (picos de salida).
    exit_tolerance_enabled boolean     NOT NULL DEFAULT false,
    exit_tolerance_min     integer     NOT NULL DEFAULT 30 CHECK (exit_tolerance_min BETWEEN 1 AND 240),
    -- El extra se cuenta en bloques completos, redondeando hacia abajo.
    rounding_enabled       boolean     NOT NULL DEFAULT false,
    rounding_block_min     integer     NOT NULL DEFAULT 30 CHECK (rounding_block_min IN (15, 30, 60)),
    -- Llegar antes del inicio del turno no genera extra.
    ignore_early_arrival   boolean     NOT NULL DEFAULT false,
    -- Si el extra del día no llega a este mínimo, no cuenta.
    daily_minimum_enabled  boolean     NOT NULL DEFAULT false,
    daily_minimum_min      integer     NOT NULL DEFAULT 30 CHECK (daily_minimum_min BETWEEN 1 AND 480),
    -- Quién genera extra: todos, nadie o solo la lista de overtime_eligible.
    eligibility            varchar(10) NOT NULL DEFAULT 'ALL' CHECK (eligibility IN ('ALL', 'NONE', 'LISTED')),
    updated_at             timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_overtime_policies_company ON overtime_policies (tenant_id) WHERE work_site_id IS NULL;
CREATE UNIQUE INDEX uq_overtime_policies_site ON overtime_policies (work_site_id) WHERE work_site_id IS NOT NULL;

COMMENT ON TABLE overtime_policies IS
    'Reglas de tiempo extra (V43). work_site_id NULL = empresa; un centro sin fila hereda la de la empresa.';

-- Quiénes generan extra cuando la política es LISTED: personas, centros, turnos o proyectos.
CREATE TABLE overtime_eligible (
    id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  uuid        NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    policy_id  uuid        NOT NULL REFERENCES overtime_policies (id) ON DELETE CASCADE,
    kind       varchar(12) NOT NULL CHECK (kind IN ('USER', 'WORK_SITE', 'SHIFT', 'PROJECT')),
    ref_id     uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_overtime_eligible UNIQUE (policy_id, kind, ref_id)
);
