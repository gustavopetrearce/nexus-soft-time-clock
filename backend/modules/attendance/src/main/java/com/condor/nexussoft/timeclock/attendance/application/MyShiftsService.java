package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.port.in.MyShiftsUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.SchedulePolicyPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.SchedulePolicyPort.ShiftSlot;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class MyShiftsService implements MyShiftsUseCase {

    private static final Duration HORIZON = Duration.ofHours(24);

    private final SchedulePolicyPort schedule;
    private final Clock clock;

    public MyShiftsService(SchedulePolicyPort schedule, Clock clock) {
        this.schedule = schedule;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShiftSlot> upcoming(UUID tenantId, UUID userId) {
        Instant now = clock.instant();
        return schedule.upcoming(tenantId, userId, now, now.plus(HORIZON));
    }
}
