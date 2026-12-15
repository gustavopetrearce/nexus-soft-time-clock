package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.port.in.LateArrivalDecisionUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.AttendanceRepositoryPort;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El alcance (quién puede decidir) lo aplica quien llama: la bandeja de incidencias. */
@Service
public class LateArrivalDecisionService implements LateArrivalDecisionUseCase {

    private final AttendanceRepositoryPort attendance;

    public LateArrivalDecisionService(AttendanceRepositoryPort attendance) {
        this.attendance = attendance;
    }

    @Override
    @Transactional
    public boolean decide(UUID tenantId, UUID attendanceId, boolean approve) {
        return attendance.decideLateEntry(tenantId, attendanceId, approve);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isPending(UUID tenantId, UUID attendanceId) {
        return attendance.isPendingLateEntry(tenantId, attendanceId);
    }
}
