package com.condor.nexussoft.timeclock.reporting.application;

/**
 * Fila del desglose de horas por proyecto (CU-09): un colaborador aparece tantas veces como proyectos
 * en los que haya trabajado dentro del rango. {@code projectCode}/{@code projectName} nulos agrupan las
 * horas sin proyecto (contrato por turno o sin contrato).
 */
public record ProjectHoursRow(
        String employeeNumber,
        String employeeName,
        String projectCode,
        String projectName,
        double workedHours,
        double overtimeHours,
        double totalHours,
        /** Tiempo fuera de horario real (V43): lo trabajado de más, antes de las reglas de extra. */
        double outsideScheduleHours) {

    /** Sin reglas de extra el tiempo fuera de horario coincide con el extra. */
    public ProjectHoursRow(String employeeNumber, String employeeName, String projectCode, String projectName,
                           double workedHours, double overtimeHours, double totalHours) {
        this(employeeNumber, employeeName, projectCode, projectName, workedHours, overtimeHours, totalHours,
                overtimeHours);
    }

    /** Construye la fila a partir de los agregados crudos (minutos), con el mismo redondeo que por centro. */
    public static ProjectHoursRow of(String employeeNumber, String employeeName, String projectCode,
                                     String projectName, double workedMinutes, double overtimeMinutes) {
        return of(employeeNumber, employeeName, projectCode, projectName, workedMinutes, overtimeMinutes,
                overtimeMinutes);
    }

    /** Con el tiempo fuera de horario real ({@code outsideMinutes}) además del extra pagable. */
    public static ProjectHoursRow of(String employeeNumber, String employeeName, String projectCode,
                                     String projectName, double workedMinutes, double overtimeMinutes,
                                     double outsideMinutes) {
        SiteHoursRow h = SiteHoursRow.of(employeeNumber, employeeName, null, workedMinutes, overtimeMinutes,
                outsideMinutes);
        return new ProjectHoursRow(employeeNumber, employeeName, projectCode, projectName,
                h.workedHours(), h.overtimeHours(), h.totalHours(), h.outsideScheduleHours());
    }
}
