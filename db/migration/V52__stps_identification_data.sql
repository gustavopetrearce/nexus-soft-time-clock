-- =====================================================================
-- V52 — Datos de identificación del Registro Electrónico de la Jornada
-- Nexus Soft Time Clock — PostgreSQL
--
-- Disposición Cuarta (DOF 16/12/2026, STPS): el registro debe identificar
--   II.  a la persona empleadora: razón social, RFC o registro patronal;
--   III. a la persona trabajadora: nombre, CURP y puesto o categoría.
--
-- Añade, todas opcionales para no romper empresas y colaboradores existentes:
--   companies.rfc                    RFC de la empresa (12 moral / 13 física).
--   companies.employer_registration  Registro patronal IMSS (11 caracteres).
--   employee_profiles.curp           CURP (18), única por empresa.
--   employee_profiles.job_title      Puesto o categoría (texto libre).
--
-- La aplicación normaliza (mayúsculas, sin espacios ni guiones) antes de
-- guardar; los CHECK solo impiden formatos imposibles si alguien escribe
-- directo en la base.
-- =====================================================================

ALTER TABLE companies
    ADD COLUMN rfc                   varchar(13),
    ADD COLUMN employer_registration varchar(11),
    ADD CONSTRAINT ck_companies_rfc
        CHECK (rfc IS NULL OR rfc ~ '^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$'),
    ADD CONSTRAINT ck_companies_employer_registration
        CHECK (employer_registration IS NULL OR employer_registration ~ '^[A-Z0-9][0-9]{10}$');

ALTER TABLE employee_profiles
    ADD COLUMN curp      varchar(18),
    ADD COLUMN job_title varchar(120),
    ADD CONSTRAINT ck_employee_profiles_curp
        CHECK (curp IS NULL OR curp ~ '^[A-Z][AEIOUX][A-Z]{2}[0-9]{6}[HMX][A-Z]{2}[B-DF-HJ-NP-TV-Z]{3}[A-Z0-9][0-9]$');

-- Una CURP identifica a una sola persona dentro de la empresa.
CREATE UNIQUE INDEX uq_employee_profiles_tenant_curp
    ON employee_profiles (tenant_id, curp) WHERE curp IS NOT NULL;
