package com.condor.nexussoft.timeclock.reporting.application;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Jornada con tiempo extra que requiere aprobación (V44). {@code payableMinutes} es el extra tras
 * las reglas; {@code outsideMinutes}, el tiempo fuera de horario real.
 *
 * @param status {@code PENDING}, {@code APPROVED} o {@code REJECTED}
 */
public record OvertimeApprovalRow(
        UUID entryRecordId,
        UUID userId,
        String employeeNumber,
        String employeeName,
        String workCenter,
        LocalDate workDate,
        OffsetDateTime entryAt,
        OffsetDateTime exitAt,
        int outsideMinutes,
        int payableMinutes,
        String status,
        Integer approvedMinutes,
        String note,
        String decidedBy,
        OffsetDateTime decidedAt) {
}
