import { translateOr } from '../../core/i18n/translate-or';
import { humanizeCode } from '../incidents/incident.labels';

/** `AttendanceRegistered` / `UserJpaEntity` → «Attendance registered» / «User»: legible si falta la clave. */
function humanizeClass(name: string): string {
  const words = name.replace(/JpaEntity$/, '').replace(/([a-z0-9])([A-Z])/g, '$1_$2');
  return humanizeCode(words);
}

/**
 * Acción de la bitácora en el idioma activo: CREATE/UPDATE/DELETE de una entidad o el evento de
 * dominio (`AttendanceRejected`, `UserLoggedIn`…).
 */
export function auditActionLabel(action: string): string {
  return translateOr(`audit.actions.${action}`, /^[A-Z_]+$/.test(action) ? humanizeCode(action) : humanizeClass(action));
}

/** Recurso de la bitácora: el servidor guarda el nombre de la clase (`UserJpaEntity`, `AttendanceRegistered`). */
export function auditResourceLabel(resource: string): string {
  const key = resource.replace(/JpaEntity$/, '');
  return translateOr(`audit.resources.${key}`, humanizeClass(resource));
}
