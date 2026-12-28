---
name: attendance-domain
description: Reglas de checadas, QR, GPS, turnos, contratos, incidencias y sincronización.
---

# attendance-domain

- Inspecciona RegisterAttendanceService, puertos, pruebas y migraciones vigentes. No copies reglas de otros productos.
- Conserva idempotencia por tenant y operationUuid; reenvíos recuperan resultado previo. No consumas indiscriminadamente el nonce de QR reutilizable; respeta QR rotativo y políticas vigentes.
- Preserva validaciones de QR firmado, antifraude, dispositivo, geocerca/precisión, horario, secuencia y evidencia/biometría según configuración. Camino sin centro solo si está habilitado, con controles y bandera existentes.
- Distingue hora oficial del servidor, hora de evento para evaluación offline según política y hora declarada. Respeta zona de horario/centro/empresa, turnos nocturnos y Clock inyectado.
- Mantén contratos, descansos, cancelaciones, incidencias, horas extra y eventos. No inventes transiciones. El servidor decide el veredicto y el móvil lo aplica.
- Prueba duplicados, reintentos, medianoche, aislamiento, geocercas y escenarios online/offline afectados.
- Estados: solo `ACCEPTED` cuenta en reportes. Entrada después de la tolerancia según `company_settings.late_arrival_mode` (V50, `LateArrivalGate`): `ALLOW` la acepta como retardo; `APPROVAL` la deja `PENDING_REVIEW`, que sigue en la secuencia como último evento y hace que todo lo demás se rechace con `LATE_APPROVAL_PENDING` hasta que el supervisor decide el RETARDO, y si lo rechaza otra ENTRADA tarde a ese turno ese día se rechaza con `LATE_DAY_BLOCKED`; `BLOCK` la rechaza con `LATE_NOT_ALLOWED`. En los tres, un permiso `LATE_ARRIVAL` aprobado para el día deja entrar normal. Llegar temprano (dentro de la ventana) siempre se acepta; si genera extra lo decide `ignore_early_arrival` de las reglas de tiempo extra.
- Qué días rige un turno (V48): `ShiftAssignment.appliesOn` (vigencia, `weekdays`, rotación `every_weeks` desde el lunes de `valid_from`). El reporte (`AttendanceSummaryService`, días esperados) repite la regla en SQL: si cambia, cambian los dos. `weekdays` NULL = todos los días al checar y lunes a viernes en el reporte. Las extras se miden contra `min(jornada neta, máximo legal de workday_type)` en `JourneySegmentsSql.shift_net`.
- Empalmes al asignar turnos: `ShiftAssignment.sharedDays` (vigencias, días y fase de rotación) y `Shift.overlapWith` (horas, incluido el nocturno que invade la mañana). Si chocan, 409 `SHIFT_OVERLAP` con quién, qué turno, días y horas; en lote no se asigna a nadie.
- Relojes físicos (V49, ADR-014): Hikvision por ISAPI "HTTP Listening" en `/api/v1/clock-events/{clave}` (`ClockEventController`, `ClockEventService`) pasan por `RegisterExternalAttendanceService.registerFromClock`, con las mismas reglas que la API externa. Solo cuentan los eventos `majorEventType` 5 con `employeeNoString` (código de empleado). Sin tipo se deduce con `EventTypeInference`. El `operationUuid` sale de reloj+serialNo+hora.
- Editar o quitar asignaciones: `PUT`/`DELETE /api/v1/shift-assignments/{id}` (`schedule:manage`). El PUT no cambia al colaborador y valida empalmes con el mismo código que asignar, sin contarse a sí misma. Los reportes leen las asignaciones vigentes, así que borrar cambia también los días pasados: para conservar el historial, pon `validTo`.
- Fuentes: backend/modules/{attendance,sync,scheduling,geofencing,antifraud}, docs/iteracion-08-registro-asistencia/, docs/iteracion-09-sync-offline/ y ADR-003, ADR-004, ADR-006.
