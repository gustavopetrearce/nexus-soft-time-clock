-- =====================================================================
-- V44 — Aprobación del tiempo extra por el supervisor
--
-- Una empresa o un centro pueden exigir que cada tiempo extra se apruebe
-- antes de pagarse (overtime_policies.requires_approval). El extra de una
-- jornada se sigue calculando al vuelo en los reportes; aquí solo se guarda
-- la decisión, ligada a la ENTRADA que abre la jornada. Sin decisión, el
-- extra queda pendiente y no se paga.
-- =====================================================================

ALTER TABLE overtime_policies
    ADD COLUMN requires_approval boolean NOT NULL DEFAULT false;

CREATE TABLE overtime_approvals (
    id               uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        uuid         NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    user_id          uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- attendance_records está particionada, así que no admite FK: se valida al decidir.
    entry_record_id  uuid         NOT NULL,
    work_date        date         NOT NULL,
    status           varchar(10)  NOT NULL CHECK (status IN ('APPROVED', 'REJECTED')),
    -- Extra calculado al decidir, y lo aprobado (puede ser menos). Nulo si se rechazó.
    computed_minutes integer      NOT NULL CHECK (computed_minutes >= 0),
    approved_minutes integer      CHECK (approved_minutes >= 0),
    note             varchar(500),
    decided_by       uuid         REFERENCES users (id) ON DELETE SET NULL,
    decided_at       timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_overtime_approvals_entry UNIQUE (tenant_id, entry_record_id)
);

CREATE INDEX ix_overtime_approvals_tenant_date ON overtime_approvals (tenant_id, work_date);

COMMENT ON TABLE overtime_approvals IS
    'Decisión del supervisor sobre el extra de una jornada (V44), identificada por su ENTRADA.';

-- =====================================================================
-- RBAC — overtime:approve para administradores, RR. HH. y supervisores
-- Los permisos viajan en el JWT: el usuario debe volver a iniciar sesión.
-- =====================================================================
INSERT INTO permissions (code, resource, action, description) VALUES
    ('overtime:approve', 'overtime', 'approve', 'Aprobar o rechazar tiempo extra')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r JOIN permissions p ON p.code = 'overtime:approve'
WHERE r.code IN ('COMPANY_ADMIN', 'HR_ADMIN', 'SUPERVISOR')
ON CONFLICT DO NOTHING;
