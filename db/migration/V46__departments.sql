-- =====================================================================
-- V46 — Departamentos (áreas) de la empresa
--
-- Un departamento tiene un supervisor y su personal. Un colaborador
-- pertenece a lo más a un departamento (PK en user_id).
--
-- Alcance de aprobación (vive en hr, DepartmentScopeQuery):
--   * Quien tiene department:manage (admin de empresa, RR. HH.) aprueba
--     vacaciones y permisos de cualquiera.
--   * Cualquier otro aprobador (supervisor) solo los de los colaboradores
--     de los departamentos que supervisa, y los de quien no tiene
--     departamento (comportamiento previo, para no dejar sin aprobador a
--     las empresas que aún no los usan).
--
-- RBAC
--   department:manage → crear/editar departamentos y asignar personal
--                       (COMPANY_ADMIN, HR_ADMIN). Viaja en el JWT: aplica
--                       tras volver a iniciar sesión.
-- =====================================================================
CREATE TABLE departments (
    id                 uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          uuid         NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    name               varchar(120) NOT NULL CHECK (length(trim(name)) > 0),
    supervisor_user_id uuid         NOT NULL REFERENCES users (id),
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_departments_tenant_name ON departments (tenant_id, lower(name));
CREATE INDEX ix_departments_supervisor ON departments (tenant_id, supervisor_user_id);

CREATE TRIGGER trg_departments_updated_at BEFORE UPDATE ON departments
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

CREATE TABLE department_members (
    user_id       uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    department_id uuid NOT NULL REFERENCES departments (id) ON DELETE CASCADE,
    tenant_id     uuid NOT NULL REFERENCES companies (id) ON DELETE CASCADE
);

CREATE INDEX ix_department_members_department ON department_members (department_id);

COMMENT ON TABLE departments IS
    'Departamentos o áreas de la empresa. Solo su supervisor (o quien tiene department:manage) '
    'aprueba vacaciones y permisos de su personal.';
COMMENT ON TABLE department_members IS
    'Personal de cada departamento; un colaborador pertenece a lo más a uno.';

INSERT INTO permissions (code, resource, action, description) VALUES
    ('department:manage', 'department', 'manage',
     'Administrar departamentos y su personal; aprobar solicitudes de cualquier departamento')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r JOIN permissions p ON p.code = 'department:manage'
WHERE r.code IN ('COMPANY_ADMIN','HR_ADMIN')
ON CONFLICT DO NOTHING;
