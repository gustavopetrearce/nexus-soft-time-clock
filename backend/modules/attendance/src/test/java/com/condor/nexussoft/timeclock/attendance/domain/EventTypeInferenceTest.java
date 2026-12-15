package com.condor.nexussoft.timeclock.attendance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.condor.nexussoft.timeclock.attendance.domain.AttendanceSequenceValidator.LastEvent;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EventTypeInferenceTest {

    private static Optional<LastEvent> after(AttendanceEventType type) {
        return Optional.of(new LastEvent(type, null));
    }

    @Test
    void deduceElTipoDeLaJornada() {
        assertThat(EventTypeInference.infer(Optional.empty())).isEqualTo(AttendanceEventType.ENTRADA);
        assertThat(EventTypeInference.infer(after(AttendanceEventType.SALIDA))).isEqualTo(AttendanceEventType.ENTRADA);
        assertThat(EventTypeInference.infer(after(AttendanceEventType.ENTRADA))).isEqualTo(AttendanceEventType.SALIDA);
        assertThat(EventTypeInference.infer(after(AttendanceEventType.FIN_DESCANSO))).isEqualTo(AttendanceEventType.SALIDA);
        assertThat(EventTypeInference.infer(after(AttendanceEventType.INICIO_DESCANSO)))
                .isEqualTo(AttendanceEventType.FIN_DESCANSO);
    }
}
