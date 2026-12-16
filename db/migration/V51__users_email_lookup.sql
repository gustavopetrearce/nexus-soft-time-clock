-- =====================================================================
-- V51 · Login sin código de empresa ni dominio corporativo
-- ---------------------------------------------------------------------
-- Si el correo no es del dominio de la empresa, el login busca al
-- usuario por correo en todas las empresas (uq_users_tenant_email
-- empieza por tenant_id y no sirve para esa búsqueda).
-- =====================================================================
CREATE INDEX ix_users_tenant_email_lookup ON users (email) WHERE tenant_id IS NOT NULL;
