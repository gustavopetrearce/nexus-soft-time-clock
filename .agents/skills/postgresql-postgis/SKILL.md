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
- Fuentes: db/migration/, ADR-002, ADR-003 y ADR-009 en docs/iteracion-02-arquitectura/adr/.
