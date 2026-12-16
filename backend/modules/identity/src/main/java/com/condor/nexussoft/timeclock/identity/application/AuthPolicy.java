package com.condor.nexussoft.timeclock.identity.application;

import java.time.Duration;

/**
 * Política de autenticación (valores por defecto de plataforma; en el futuro pueden
 * derivarse de {@code company_settings} por tenant).
 *
 * <p>Bloqueo corto (RN-40): 10 intentos y 1 minuto. Quien olvida su contraseña cerca de la hora de
 * checar casi no espera, y adivinar contraseñas sigue siendo lento (unas 600 por hora por cuenta).
 * Se ajusta con {@code security.auth.max-failed-logins} y {@code security.auth.lock-minutes}.
 */
public record AuthPolicy(int maxFailedLogins, Duration lockDuration, Duration refreshTtl) {

    public static AuthPolicy defaults() {
        return new AuthPolicy(10, Duration.ofMinutes(1), Duration.ofDays(30));
    }
}
