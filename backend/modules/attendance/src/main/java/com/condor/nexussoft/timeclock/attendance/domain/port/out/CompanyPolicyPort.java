package com.condor.nexussoft.timeclock.attendance.domain.port.out;

import java.util.UUID;

/**
 * Política de registro por defecto de la empresa ({@code company_settings}). Es la base sobre la
 * que cada centro puede aplicar overrides: una columna a {@code NULL} en {@code work_sites}
 * significa «heredar de aquí», tal como documenta la migración V3.
 */
public interface CompanyPolicyPort {

    /** Default de {@code company_settings.open_shift_max_hours} (V23). */
    int DEFAULT_OPEN_SHIFT_MAX_HOURS = 16;

    CompanyPolicy find(UUID tenantId);

    /**
     * @param defaultGpsAccuracyMaxM umbral de precisión GPS por defecto del tenant.
     * @param requirePhoto           la empresa exige evidencia fotográfica (HU-13 CA1).
     * @param requireBiometric       la empresa exige verificación biométrica (HU-14 CA1).
     * @param openShiftMaxHours      horas durante las que una jornada sin SALIDA sigue abierta (RN-12).
     * @param sitelessAttendanceEnabled la empresa admite registrar sin centro de trabajo (V25):
     *                               QR de empresa, sin validación de geocerca y con foto obligatoria.
     * @param lateArrivalMode        qué pasa con una ENTRADA después de la tolerancia (V50).
     */
    record CompanyPolicy(Integer defaultGpsAccuracyMaxM, boolean requirePhoto, boolean requireBiometric,
                         int openShiftMaxHours, boolean sitelessAttendanceEnabled, LateArrivalMode lateArrivalMode) {

        /**
         * Tenant sin fila de configuración: se asume la política más permisiva, salvo el camino sin
         * centro, que es una excepción a activar deliberadamente y nunca por ausencia de datos.
         */
        public static CompanyPolicy defaults() {
            return new CompanyPolicy(null, false, false, DEFAULT_OPEN_SHIFT_MAX_HOURS, false, LateArrivalMode.APPROVAL);
        }
    }

    /** {@code company_settings.late_arrival_mode} (V50). */
    enum LateArrivalMode {
        /** Se acepta y queda como retardo. */
        ALLOW,
        /** Espera al supervisor; si la rechaza, ese día ya no vuelve a entrar a ese turno. */
        APPROVAL,
        /** Se rechaza salvo permiso de entrada tarde aprobado. */
        BLOCK;

        /** Valor desconocido o nulo: el modo por defecto del esquema. */
        public static LateArrivalMode of(String raw) {
            if (raw == null) return APPROVAL;
            try {
                return valueOf(raw);
            } catch (IllegalArgumentException e) {
                return APPROVAL;
            }
        }
    }
}
