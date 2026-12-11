package com.condor.nexussoft.timeclock.reporting.infrastructure.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Correo al colaborador cuando se decide su tiempo extra (V44).
 *
 * @param enabled   por defecto sigue al correo de bienvenida: solo donde hay SMTP real.
 * @param from      remitente, p. ej. {@code Nexus Time <notificaciones@dominio.com>}.
 * @param portalUrl URL del portal web, para el enlace del pie (opcional).
 */
@ConfigurationProperties(prefix = "overtime-mail")
public record OvertimeMailProperties(boolean enabled, String from, String portalUrl) {
}
