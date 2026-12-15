package com.condor.nexussoft.timeclock.attendance.infrastructure.web;

import com.condor.nexussoft.timeclock.attendance.application.ClockEventService;
import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Destino del "HTTP Listening" de relojes Hikvision (ISAPI, V49). Es anónimo: el reloj no inicia
 * sesión y lo identifica la clave secreta de la URL (se guarda su SHA-256), más sus IPs permitidas si
 * se configuraron. El evento llega como JSON o, si el reloj adjunta la foto, como multipart con la
 * parte {@code event_log}; la foto no se guarda.
 */
@RestController
@RequestMapping("/api/v1/clock-events")
public class ClockEventController {

    private final ClockEventService events;

    public ClockEventController(ClockEventService events) {
        this.events = events;
    }

    @PostMapping("/{token}")
    public ResponseEntity<Void> receive(@PathVariable String token, HttpServletRequest request) throws IOException {
        Optional<TimeClock> clock = events.authorize(token, request.getRemoteAddr());
        if (clock.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        TenantContext.set(clock.get().tenantId());
        try {
            events.receive(clock.get(), eventJson(request));
            return ResponseEntity.ok().build();
        } finally {
            TenantContext.clear();
        }
    }

    private static String eventJson(HttpServletRequest request) throws IOException {
        String type = request.getContentType();
        if (type != null && type.toLowerCase().startsWith(MediaType.MULTIPART_FORM_DATA_VALUE)) {
            try {
                for (Part part : request.getParts()) {
                    String partType = part.getContentType();
                    if ("event_log".equals(part.getName()) || (partType != null && partType.contains("json"))) {
                        return new String(part.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    }
                }
            } catch (jakarta.servlet.ServletException e) {
                return null;
            }
            return null;
        }
        return new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
}
