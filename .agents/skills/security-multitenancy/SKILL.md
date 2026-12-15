---
name: security-multitenancy
description: JWT, RBAC, aislamiento multiempresa y protección de datos y evidencias.
---

# security-multitenancy

- Deriva tenant y actor del contexto autenticado, no de parámetros no confiables. Aplica alcance también a reportes, exportaciones, WebSocket, caché y operaciones externas.
- Respeta permisos y excepciones explícitas de SUPER_ADMIN. No amplíes privilegios ni desactives filtros para resolver errores. Prueba acceso cruzado y ausencia de permisos.
- Conserva JWT/refresh, device binding, firmas QR y controles antifraude. No registres tokens, claves, biometría, fotos ni ubicación precisa.
- Evidencias MinIO privadas y URLs limitadas según flujo existente. Secretos fuera del repositorio; defaults locales nunca en producción.
- Fuentes: backend/modules/identity/, backend/platform/ y ADR-002, ADR-006, ADR-007, ADR-008, ADR-013.
