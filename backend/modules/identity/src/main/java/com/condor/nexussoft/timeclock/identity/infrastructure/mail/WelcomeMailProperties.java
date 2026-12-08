package com.condor.nexussoft.timeclock.identity.infrastructure.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Correo de bienvenida al dar de alta usuarios (formulario o importación masiva).
 *
 * @param enabled    apagado por defecto: solo se activa donde hay SMTP configurado.
 * @param from       remitente, p. ej. {@code Nexus Time <notificaciones@dominio.com>}.
 * @param portalUrl  URL del portal web.
 * @param androidUrl enlace de Google Play.
 * @param iosUrl     enlace de App Store.
 */
@ConfigurationProperties(prefix = "welcome-mail")
public record WelcomeMailProperties(boolean enabled, String from, String portalUrl, String androidUrl,
                                    String iosUrl) {
}
