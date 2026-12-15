package com.condor.nexussoft.timeclock.attendance.domain.port.in;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import java.util.List;
import java.util.UUID;

/** Alta y mantenimiento de relojes físicos por empresa (V49). */
public interface TimeClockUseCase {

    record ClockData(String name, UUID workSiteId, List<String> allowedIps, boolean active) {
    }

    /** {@code token}: la clave de la URL del reloj. Solo se entrega aquí; se guarda su hash. */
    record WithToken(TimeClock clock, String token) {
    }

    List<TimeClock> list(UUID tenantId);

    WithToken create(UUID tenantId, ClockData data);

    TimeClock update(UUID tenantId, UUID id, ClockData data);

    /** Nueva clave: la anterior deja de valer al instante y hay que reconfigurar el reloj. */
    WithToken rotateToken(UUID tenantId, UUID id);

    void delete(UUID tenantId, UUID id);
}
