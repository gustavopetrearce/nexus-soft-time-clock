---
name: security-multitenancy
description: JWT, RBAC, aislamiento multiempresa y protección de datos y evidencias.
---

# security-multitenancy

- Deriva tenant y actor del contexto autenticado, no de parámetros no confiables. Aplica alcance también a reportes, exportaciones, WebSocket, caché y operaciones externas.
- Respeta permisos y excepciones explícitas de SUPER_ADMIN. No amplíes privilegios ni desactives filtros para resolver errores. Prueba acceso cruzado y ausencia de permisos.
- Conserva JWT/refresh, device binding, firmas QR y controles antifraude. No registres tokens, claves, biometría, fotos ni ubicación precisa.
- Evidencias MinIO privadas y URLs limitadas según flujo existente. Secretos fuera del repositorio; defaults locales nunca en producción.
- Alcance de supervisor: el rol SUPERVISOR tiene los mismos permisos de aprobación que RR. HH.; el recorte lo aplica la capa de aplicación. Hoy existen el ámbito por centro (`user_work_site_scope`, RN-33, solo en horas extra) y por departamento (vacaciones, permisos e incidencias; `department:manage` = sin recorte). Reglas V53: un departamento tiene uno o más supervisores (`department_supervisors`) y basta la decisión de cualquiera; si la empresa tiene algún departamento, a quien no está en ninguno solo lo decide quien tiene `department:manage`; sin departamentos, cualquier aprobador. En vacaciones y permisos nadie, ni RR. HH., decide lo suyo (solicitud, cancelación, goce) ni registra su propia incapacidad: 403 `SELF_DECISION`; la UI oculta esas acciones. La condición SQL vive triplicada en `hr/DepartmentScopeQuery`, `incidents/IncidentScopeQuery` y `notifications/RecipientDirectoryAdapter` (a quién se avisa): si cambia la regla, cambia en las tres. Toda bandeja o aprobación nueva debe aplicar el alcance, en el listado y en la acción.
- Rutas sin token: `/api/v1/clock-events/*` (relojes) se protege con una clave en la URL; se guarda solo su SHA-256, como debe hacerse con cualquier clave nueva, y opcionalmente con IPs permitidas. El filtro por IP depende de que NGINX sobrescriba `X-Forwarded-For` en esa ruta (`locations.conf`); en `/api` general se añade y Spring toma la primera, falsificable.
- Fuentes: backend/modules/identity/, backend/platform/ y ADR-002, ADR-006, ADR-007, ADR-008, ADR-013.
