---
name: postgresql-postgis
description: PostgreSQL 16, PostGIS 3.4, Flyway, consultas e índices.
---

# postgresql-postgis

- Inspecciona db/migration y agrega la siguiente versión libre. Nunca edites migraciones aplicadas ni reinicies datos. Considera compatibilidad y bloqueos.
- Aísla tenant_id en consultas, joins, cambios y restricciones según el modelo. Diseña índices según filtros reales; evalúa EXPLAIN en entorno seguro.
- Conserva SRID, unidades y semántica espacial; prueba límites, coordenadas inválidas y aislamiento multiempresa.
- Instantes en timestamptz, horas de pared en time. No reintroduzcas hibernate.jdbc.time_zone (ADR-003); usa zona de negocio proveniente de datos.
- Prueba migraciones y consultas con PostgreSQL/PostGIS real mediante Testcontainers cuando corresponda. No ejecutes SQL destructivo en producción.
- Permiso nuevo: insértalo en `permissions` y asígnalo con `role_permissions` por `r.code IN (...)` **sin filtrar `tenant_id`**, para cubrir los roles plantilla y los ya instanciados de cada empresa (patrón de V40). Los permisos viajan en el JWT: aplican tras volver a iniciar sesión.
- Antes de numerar, revisa también las ramas abiertas (`git branch -r`): dos PR con la misma `V<n>` chocan en Flyway al mergear.
- Fuentes: db/migration/, ADR-002, ADR-003 y ADR-009 en docs/iteracion-02-arquitectura/adr/.
