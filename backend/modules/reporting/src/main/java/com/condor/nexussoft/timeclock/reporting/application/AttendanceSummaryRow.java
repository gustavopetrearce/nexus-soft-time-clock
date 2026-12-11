package com.condor.nexussoft.timeclock.reporting.application;

/**
 * Fila agregada del reporte de asistencia por colaborador (RF-11).
 * Los nombres de campo son camelCase para serializar directamente al contrato del front.
 */
public record AttendanceSummaryRow(
        String employeeNumber,
        String employeeName,
        String workCenter,
        int expectedDays,
        int attendedDays,
        int justifiedAbsences,
        int unjustifiedAbsences,
        int lateArrivals,
        double workedHours,
        double overtimeHours,
        double totalHours,
        boolean active,
        double compliancePercentage,
        /** Tiempo fuera de horario real (V43): lo trabajado de más, antes de las reglas de extra. */
        double outsideScheduleHours,
        /** Extra que espera la aprobación del supervisor (V44); no está en {@code overtimeHours}. */
        double pendingOvertimeHours) {

    public AttendanceSummaryRow(String employeeNumber, String employeeName, String workCenter,
                                int expectedDays, int attendedDays, int justifiedAbsences,
                                int unjustifiedAbsences, int lateArrivals, double workedHours,
                                double overtimeHours, double totalHours, boolean active,
                                double compliancePercentage, double outsideScheduleHours) {
        this(employeeNumber, employeeName, workCenter, expectedDays, attendedDays, justifiedAbsences,
                unjustifiedAbsences, lateArrivals, workedHours, overtimeHours, totalHours, active,
                compliancePercentage, outsideScheduleHours, 0.0);
    }

    /** Sin reglas de extra el tiempo fuera de horario coincide con el extra. */
    public AttendanceSummaryRow(String employeeNumber, String employeeName, String workCenter,
                                int expectedDays, int attendedDays, int justifiedAbsences,
                                int unjustifiedAbsences, int lateArrivals, double workedHours,
                                double overtimeHours, double totalHours, boolean active,
                                double compliancePercentage) {
        this(employeeNumber, employeeName, workCenter, expectedDays, attendedDays, justifiedAbsences,
                unjustifiedAbsences, lateArrivals, workedHours, overtimeHours, totalHours, active,
                compliancePercentage, overtimeHours, 0.0);
    }

    /**
     * Construye la fila a partir de los agregados crudos (minutos), derivando horas totales y
     * el porcentaje de cumplimiento. Centraliza el redondeo para que el cálculo sea verificable.
     */
    public static AttendanceSummaryRow of(
            String employeeNumber,
            String employeeName,
            String workCenter,
            int expectedDays,
            int attendedDays,
            int justifiedAbsences,
            int unjustifiedAbsences,
            int lateArrivals,
            double workedMinutes,
            double overtimeMinutes,
            boolean active) {
        return of(employeeNumber, employeeName, workCenter, expectedDays, attendedDays, justifiedAbsences,
                unjustifiedAbsences, lateArrivals, workedMinutes, overtimeMinutes, overtimeMinutes, 0.0, active);
    }

    /** Con el tiempo fuera de horario real ({@code outsideMinutes}) además del extra pagable. */
    public static AttendanceSummaryRow of(
            String employeeNumber,
            String employeeName,
            String workCenter,
            int expectedDays,
            int attendedDays,
            int justifiedAbsences,
            int unjustifiedAbsences,
            int lateArrivals,
            double workedMinutes,
            double overtimeMinutes,
            double outsideMinutes,
            double pendingMinutes,
            boolean active) {

        double workedHours = round1(workedMinutes / 60.0);
        double overtimeHours = round1(overtimeMinutes / 60.0);
        double totalHours = round1(workedHours + overtimeHours);
        double compliance = expectedDays > 0 ? round1(attendedDays * 100.0 / expectedDays) : 0.0;

        return new AttendanceSummaryRow(
                employeeNumber, employeeName, workCenter,
                expectedDays, attendedDays, justifiedAbsences, unjustifiedAbsences, lateArrivals,
                workedHours, overtimeHours, totalHours, active, compliance, round1(outsideMinutes / 60.0),
                round1(pendingMinutes / 60.0));
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
