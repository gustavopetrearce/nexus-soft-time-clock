package com.condor.nexussoft.timeclock.notifications.infrastructure.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Correo al colaborador cuando se decide algo suyo (vacaciones, permisos, incapacidades, retardos).
 *
 * @param enabled   por defecto sigue al correo de bienvenida: solo donde hay SMTP real.
 * @param from      remitente, p. ej. {@code Nexus Time <notificaciones@dominio.com>}.
 * @param portalUrl URL del portal web, para el pie (opcional).
 */
@ConfigurationProperties(prefix = "notice-mail")
public record NoticeMailProperties(boolean enabled, String from, String portalUrl) {
}
