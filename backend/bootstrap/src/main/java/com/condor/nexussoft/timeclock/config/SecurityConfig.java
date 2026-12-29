package com.condor.nexussoft.timeclock.config;

import com.condor.nexussoft.timeclock.identity.infrastructure.security.ApiClientBasicAuthenticationFilter;
import com.condor.nexussoft.timeclock.identity.infrastructure.security.AuditContextFilter;
import com.condor.nexussoft.timeclock.identity.infrastructure.security.NexusJwtAuthenticationConverter;
import com.condor.nexussoft.timeclock.identity.infrastructure.security.TenantContextFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.expression.WebExpressionAuthorizationManager;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;

/**
 * Seguridad de la API (Iteración 5): stateless con JWT (resource server), RBAC por
 * método ({@code @PreAuthorize}) y filtro que fija el tenant desde el token (ADR-002/007).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           NexusJwtAuthenticationConverter jwtAuthConverter,
                                           ApiClientBasicAuthenticationFilter apiClientBasicFilter,
                                           TenantContextFilter tenantContextFilter,
                                           AuditContextFilter auditContextFilter) throws Exception {
        http
            .csrf(csrf -> csrf.disable())  // API stateless con Bearer token, no cookies de sesión
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/auth/login",
                    "/api/v1/auth/refresh",
                    "/api/v1/auth/logout",
                    "/api/v1/oauth/token",
                    "/api/v1/ping",
                    // La app pregunta qué versión hay antes de iniciar sesión (AppVersionController).
                    "/api/v1/app-version",
                    // Pantalla del QR rotativo de una sede (V41): no inicia sesión; la protege la
                    // clave de la URL (QrDisplayController).
                    "/api/v1/qr-display/*",
                    "/actuator/health/**",
                    "/actuator/info",
                    // /actuator/prometheus NO va aquí: lo protege MetricsSecurityConfig con una
                    // credencial propia. El resto de actuator cae en anyRequest().authenticated().
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    // El handshake de /ws es anónimo a la fuerza (ni WebSocket ni SockJS pueden
                    // enviar Authorization). La identidad se exige en la trama CONNECT y el
                    // destino se acota al tenant en StompAuthorizationInterceptor.
                    "/ws/**",
                    // Eventos de relojes Hikvision (ISAPI, V49): el reloj no inicia sesión; lo
                    // protege la clave secreta de su URL (ClockEventController).
                    "/api/v1/clock-events/*"
                ).permitAll()
                .requestMatchers("/api/v1/integrations/attendance")
                    .hasAuthority(NexusJwtAuthenticationConverter.EXTERNAL_ATTENDANCE_AUTHORITY)
                .requestMatchers(HttpMethod.GET, "/api/v1/integrations/users")
                    .hasAuthority(NexusJwtAuthenticationConverter.EXTERNAL_USER_LOOKUP_AUTHORITY)
                // Un token de sistema lleva tenant_id pero su sub no es un usuario: hay endpoints con
                // isAuthenticated() que lo tratarían como tal. Queda confinado a las reglas anteriores.
                .anyRequest().access(new WebExpressionAuthorizationManager(
                        "isAuthenticated() and !hasAuthority('" + NexusJwtAuthenticationConverter.CLIENT_AUTHORITY + "')"))
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthConverter)))
            .addFilterBefore(apiClientBasicFilter, BearerTokenAuthenticationFilter.class)
            .addFilterAfter(tenantContextFilter, BearerTokenAuthenticationFilter.class)
            // Después del tenant: ambos leen el token ya autenticado y el de auditoría debe
            // envolver a todo lo que escriba (RN-60).
            .addFilterAfter(auditContextFilter, TenantContextFilter.class);
        return http.build();
    }
}
