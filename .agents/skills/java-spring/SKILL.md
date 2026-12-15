---
name: java-spring
description: Desarrollo Java 21, Spring Boot 3.3.4 y arquitectura hexagonal del backend.
---

# java-spring

- Conserva los módulos Maven, bounded contexts y paquete com.condor.nexussoft.timeclock. Separa dominio, aplicación, puertos y adaptadores; el dominio no depende de infraestructura.
- Mantén contratos REST y DTOs; evita exponer entidades JPA. Usa inyección por constructor, transacciones en casos de uso y eventos/outbox existentes.
- Aplica SOLID y Strategy, Factory, Decorator o State únicamente cuando resuelvan una variación real. No conviertas el monolito modular en microservicios.
- Usa Clock inyectado, evita N+1 y consultas ilimitadas. Conserva el huso deliberadamente no UTC de las pruebas.
- Usa JUnit, ArchUnit y Testcontainers según el cambio; ejecuta `mvn -B verify` desde backend o pruebas focalizadas con -pl y -am.
- Entre módulos no hay dependencia de compilación: si un módulo necesita datos de otro (nombres de `users`, permisos, departamentos), los lee con SQL nativo en su adaptador de persistencia (`EmployeeDirectoryQuery`, `PermitPersistenceAdapter`, `OvertimeApprovalService`). No importes clases de otro módulo, salvo eventos y puertos `port.in` de uno que ya esté en tu `pom.xml` (incidents → attendance).
- Para avisar a un usuario de algo suyo que se decidió, publica `UserNotice` (shared-kernel) con `ApplicationEventPublisher` dentro de la transacción de la decisión: notifications lo guarda en la bandeja (se revierte con ella) y manda el correo tras el commit (`notice-mail`, sigue a `WELCOME_MAIL_ENABLED`). No llames a notifications directo.
- Los eventos de dominio van por el outbox (ADR-005): los listeners corren tras el commit, no en la misma transacción. En los IT el relay está frenado; para ver sus efectos (incidencias, auditoría) llama `OutboxProcessor.processOne` con los `outbox_events` PENDING del tenant (`ContractAttendanceIT`, `JornadaDosTurnosIT`).
- Errores: `DomainException` → 422, `ConflictException` → 409, `AuthorizationException` → 403, `ResourceNotFoundException` → 404 (`GlobalExceptionHandler`). hr además mapea `NoSuchElementException`/`IllegalState`/`IllegalArgument` (`HrExceptionHandler`). Las pruebas de integración viven en `bootstrap/src/test` y extienden `PostgisIntegrationTest`.
- Operaciones sobre muchos registros (asignar a un departamento): consultas fijas, no una por elemento. Trae todo con `id = ANY(?)` (`UUID[]`) o `in :ids`, agrupa en memoria y valida ahí; inserta con `JdbcTemplate.batchUpdate` (el `save` de JPA con id asignado hace un SELECT antes de cada INSERT). Todo o nada: si algo falla, lanza tras revisar todos para reportar todos los problemas juntos (`SchedulingService.assign`).
- Para validar un caso no cargues el catálogo entero: usa `select exists(...)` puntual (`DepartmentPersistenceAdapter.isEligibleSupervisor`). Los catálogos para selectores llevan tope (500).
- Fuentes: backend/pom.xml; docs/iteracion-02-arquitectura/adr/ADR-001-modular-monolith-hexagonal.md y ADR-005-event-driven-cqrs.md.
