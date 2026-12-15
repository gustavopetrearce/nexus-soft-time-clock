package com.condor.nexussoft.timeclock.shared.domain;

import java.util.UUID;

/**
 * Aviso a un usuario de que se decidió algo suyo (vacaciones, permisos, retardos). Lo publica el
 * módulo que decide, dentro de su transacción; notifications lo guarda en la bandeja y, tras el
 * commit, lo manda por correo. Título y cuerpo van en español: el portal los traduce por {@code type}.
 */
public record UserNotice(UUID tenantId, UUID userId, String type, String title, String body) {

    /** "del 03/12/2026" o "del 03/12/2026 al 05/12/2026". */
    public static String period(java.time.LocalDate start, java.time.LocalDate end) {
        var f = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
        return end == null || end.equals(start) ? "del " + f.format(start)
                : "del " + f.format(start) + " al " + f.format(end);
    }

    /** Agrega la nota de quien decidió, si la hay. */
    public static String withNote(String body, String note) {
        return note == null || note.isBlank() ? body : body + " Nota: " + note.strip();
    }
}
