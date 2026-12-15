-- El administrador de la empresa también decide el goce de sueldo de los permisos (permit:pay).
-- Antes solo RR. HH. lo tenía; en empresas sin rol de RR. HH. nadie podía decidirlo y todos los
-- permisos se quedaban «Pendiente de revisión», así que el filtro «Con goce»/«Sin goce» salía vacío.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r JOIN permissions p ON p.code = 'permit:pay'
WHERE r.code = 'COMPANY_ADMIN'
ON CONFLICT DO NOTHING;
