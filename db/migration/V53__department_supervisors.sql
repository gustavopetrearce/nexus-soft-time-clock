-- =====================================================================
-- V53 — Varios supervisores por departamento
--
-- Cualquiera de los supervisores del departamento decide las solicitudes de su personal; basta uno.
-- El supervisor único de V46 pasa a la tabla nueva y la columna se retira: con las dos habría dos
-- fuentes de verdad para el alcance de aprobación.
-- =====================================================================
CREATE TABLE department_supervisors (
    department_id uuid NOT NULL REFERENCES departments (id) ON DELETE CASCADE,
    user_id       uuid NOT NULL REFERENCES users (id),
    tenant_id     uuid NOT NULL REFERENCES companies (id) ON DELETE CASCADE,
    PRIMARY KEY (department_id, user_id)
);

CREATE INDEX ix_department_supervisors_user ON department_supervisors (tenant_id, user_id);

INSERT INTO department_supervisors (department_id, user_id, tenant_id)
SELECT id, supervisor_user_id, tenant_id FROM departments;

DROP INDEX ix_departments_supervisor;
ALTER TABLE departments DROP COLUMN supervisor_user_id;

COMMENT ON TABLE department_supervisors IS
    'Supervisores de cada departamento (al menos uno, lo exige la aplicación). Cualquiera de ellos '
    'aprueba las vacaciones, permisos e incidencias de su personal.';
