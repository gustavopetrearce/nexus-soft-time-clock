package com.condor.nexussoft.timeclock.attendance.domain.port.in;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import java.util.List;
import java.util.UUID;

/** Alta y mantenimiento de relojes físicos por empresa (V49). */
public interface TimeClockUseCase {

    record ClockData(String serialNumber, String name, UUID workSiteId, List<String> allowedIps, boolean active) {
    }

    List<TimeClock> list(UUID tenantId);

    TimeClock create(UUID tenantId, ClockData data);

    TimeClock update(UUID tenantId, UUID id, ClockData data);

    void delete(UUID tenantId, UUID id);
}
