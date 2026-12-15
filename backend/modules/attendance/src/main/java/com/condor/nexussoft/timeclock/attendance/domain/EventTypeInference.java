package com.condor.nexussoft.timeclock.attendance.domain;

import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator.LastEvent;
import java.util.Optional;

/**
 * Tipo de una marca que llegó sin él (reloj físico en el que solo se pone el dedo), deducido de la
 * jornada: sin jornada abierta es ENTRADA; en descanso, FIN_DESCANSO; con jornada abierta, SALIDA.
 * Los descansos solo se distinguen si el reloj los manda (tecla de descanso).
 */
public final class EventTypeInference {

    private EventTypeInference() {
    }

    /** {@code last}: último evento aceptado o en revisión dentro de la ventana de jornada abierta. */
    public static AttendanceEventType infer(Optional<LastEvent> last) {
        if (last.isEmpty() || last.get().type() == AttendanceEventType.SALIDA) {
            return AttendanceEventType.ENTRADA;
        }
        return last.get().type() == AttendanceEventType.INICIO_DESCANSO
                ? AttendanceEventType.FIN_DESCANSO
                : AttendanceEventType.SALIDA;
    }
}
