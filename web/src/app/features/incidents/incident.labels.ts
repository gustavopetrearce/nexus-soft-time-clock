import { humanizeCode } from '../../core/i18n/humanize-code';
import { translateOr } from '../../core/i18n/translate-or';

/** Tipo de incidencia (enum del backend) en el idioma activo. */
export function incidentTypeLabel(type: string): string {
  return translateOr(`incidents.types.${type}`, type);
}

/** Prioridad (HIGH · MEDIUM · LOW) en el idioma activo. */
export function priorityLabel(priority: string): string {
  return translateOr(`incidents.priorities.${priority}`, priority);
}

export { humanizeCode };

/** Motivo de rechazo de un registro (enum RejectionReason) en el idioma activo. */
export function rejectionLabel(code: string): string {
  return translateOr(`attendance.rejection.${code}`, humanizeCode(code));
}

/**
 * Descripción de la incidencia en el idioma activo. El servidor guarda textos como
 * «Registro rechazado: OUT_OF_GEOFENCE»; se traduce el texto y el motivo. Una descripción escrita a
 * mano se muestra tal cual.
 */
export function incidentDescription(description: string): string {
  const text = description.trim();
  let m = /^Registro rechazado:\s*([A-Z][A-Z0-9_]+)$/.exec(text);
  if (m) return desc('rejected', `Registro rechazado: ${rejectionLabel(m[1])}`, { reason: rejectionLabel(m[1]) });
  m = /^Retardo de (\d+) min$/.exec(text);
  if (m) return desc('late', text, { minutes: m[1] });
  m = /^([A-Z_]+) fuera de la ventana del turno$/.exec(text);
  if (m) return desc('outOfWindow', text, { event: eventLabel(m[1]) });
  m = /^([A-Z_]+) sin turno asignado vigente$/.exec(text);
  if (m) return desc('noShift', text, { event: eventLabel(m[1]) });
  m = /^([A-Z_]+) fuera de la vigencia del contrato por proyecto$/.exec(text);
  if (m) return desc('outOfContract', text, { event: eventLabel(m[1]) });
  m = /^(.*:\s*)([A-Z][A-Z0-9_]{2,})$/.exec(text);
  return m ? `${m[1]}${rejectionLabel(m[2])}` : description;
}

/** Nota de resolución que escribe el servidor («Marcación cancelada: causa») en el idioma activo. */
export function resolutionNote(note: string): string {
  const m = /^Marcación cancelada:\s*([\s\S]*)$/.exec(note);
  return m ? desc('attendanceCancelled', note, { reason: m[1] }) : note;
}

/** Tipo de marcación (ENTRADA, SALIDA…) en el idioma activo. */
export function eventLabel(code: string): string {
  return translateOr(`attendance.event.${code}`, humanizeCode(code));
}

function desc(key: string, fallback: string, params: Record<string, unknown>): string {
  return translateOr(`incidents.desc.${key}`, fallback, params);
}
