-- =====================================================================
-- V40 — Los permisos los solicita el colaborador
--
-- Hasta V39 el personal (admin, RR. HH., supervisor) registraba los permisos
-- y nacían APPROVED; el colaborador solo podía solicitar una incapacidad.
-- Ahora es al revés, como las vacaciones:
--   * El colaborador SOLICITA sus permisos (entrada tarde, salida temprano,
--     falta) desde la app: nacen PENDING, con observaciones obligatorias
--     (ck_permits_request_notes, V36), y los resuelve quien tiene
--     permit:manage (los mismos que aprueban vacaciones).
--   * El personal solo REGISTRA incapacidades (falta + INCAPACIDAD), que
--     nacen APPROVED. El colaborador ya no las solicita.
-- La regla vive en PermitService; aquí solo el permiso nuevo.
--
-- RBAC
--   permit:request → solicitar permisos propios (mismo reparto que
--                    vacation:request, V15: EMPLOYEE, HR_ADMIN, COMPANY_ADMIN).
--                    Quien tiene permit:manage también puede solicitar los suyos.
-- Se asigna a los roles plantilla y a los ya instanciados de cada empresa.
-- Los permisos viajan en el JWT: aplica tras volver a iniciar sesión.
-- =====================================================================
INSERT INTO permissions (code, resource, action, description) VALUES
    ('permit:request', 'permit', 'request', 'Solicitar permisos propios (entrada tarde, salida temprano, falta)')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r JOIN permissions p ON p.code = 'permit:request'
WHERE r.code IN ('EMPLOYEE','HR_ADMIN','COMPANY_ADMIN')
ON CONFLICT DO NOTHING;

COMMENT ON COLUMN permits.requested_by IS
    'Colaborador que solicitó el permiso desde la app; NULL si lo registró el personal (solo incapacidades desde V40).';
