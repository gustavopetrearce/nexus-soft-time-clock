package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.RegisterExternalAttendanceUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.RegisterExternalAttendanceUseCase.ExternalAttendanceCommand;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.TimeClockRepositoryPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Eventos que empuja un reloj Hikvision por ISAPI ("HTTP Listening"). Solo interesan los de control
 * de acceso con persona identificada: {@code eventType = AccessControllerEvent},
 * {@code majorEventType = 5} y {@code employeeNoString}, que es el código de empleado en Nexus. El
 * resto (latidos, puerta, alarmas, intentos fallidos sin persona) se acusa y se ignora.
 *
 * <p>Siempre se responde 200 a un reloj válido, aunque la marca se rechace, para que no reenvíe sin
 * fin; el rechazo queda registrado como cualquier marca. El {@code operationUuid} se deriva del
 * reloj, su número de evento y la hora: un reenvío no duplica.</p>
 */
@Service
public class ClockEventService {

    private static final Logger log = LoggerFactory.getLogger(ClockEventService.class);
    private static final int ACCESS_EVENT = 5;

    private final TimeClockRepositoryPort clocks;
    private final RegisterExternalAttendanceUseCase attendance;
    private final ObjectMapper json;

    public ClockEventService(TimeClockRepositoryPort clocks, RegisterExternalAttendanceUseCase attendance,
                             ObjectMapper json) {
        this.clocks = clocks;
        this.attendance = attendance;
        this.json = json;
    }

    /** El reloj de esa clave si está activo y llama desde una IP permitida; anota el contacto. */
    public Optional<TimeClock> authorize(String token, String ip) {
        if (token == null || token.length() < 20) {
            return Optional.empty();
        }
        Optional<TimeClock> clock = clocks.findByTokenHash(TimeClockService.hash(token))
                .filter(TimeClock::active)
                .filter(c -> c.acceptsIp(ip));
        clock.ifPresentOrElse(c -> clocks.touch(c.id(), ip), () -> log.warn("Evento de reloj rechazado desde {}", ip));
        return clock;
    }

    /** Registra la marca si el evento es de una persona identificada. Devuelve si la intentó registrar. */
    public boolean receive(TimeClock clock, String eventJson) {
        JsonNode root;
        try {
            root = json.readTree(eventJson == null ? "" : eventJson);
        } catch (Exception e) {
            log.warn("Reloj {}: evento ilegible, se descarta", clock.id());
            return false;
        }
        JsonNode acs = root.path("AccessControllerEvent");
        String employee = acs.path("employeeNoString").asText(acs.path("employeeNo").asText("")).trim();
        if (!"AccessControllerEvent".equals(root.path("eventType").asText())
                || acs.path("majorEventType").asInt() != ACCESS_EVENT || employee.isEmpty()) {
            return false;
        }
        String when = root.path("dateTime").asText();
        Instant at;
        try {
            at = parseTime(when, clock);
        } catch (DateTimeParseException e) {
            log.warn("Reloj {}: hora ilegible '{}', se descarta", clock.id(), when);
            return false;
        }
        // Solo los estados de descanso fijan el tipo; entrada/salida se deducen de la jornada.
        String type = switch (acs.path("attendanceStatus").asText("")) {
            case "breakOut" -> "INICIO_DESCANSO";
            case "breakIn" -> "FIN_DESCANSO";
            default -> null;
        };
        UUID op = UUID.nameUUIDFromBytes(("hik|" + clock.id() + "|" + acs.path("serialNo").asText() + "|" + employee
                + "|" + when).getBytes(StandardCharsets.UTF_8));
        try {
            attendance.registerFromClock(clock.tenantId(), clock.id(),
                    new ExternalAttendanceCommand(op, employee, clock.workSiteId(), type, at));
        } catch (RuntimeException e) {
            // Empleado que no existe en Nexus, inactivo, hora fuera de rango (>72 h)...
            log.warn("Reloj {}: marca no registrada ({})", clock.id(), e.getMessage());
        }
        return true;
    }

    /** ISAPI manda ISO-8601 con desfase; si no lo trae, se usa la zona del centro. */
    private static Instant parseTime(String when, TimeClock clock) {
        try {
            return OffsetDateTime.parse(when).toInstant();
        } catch (DateTimeParseException e) {
            return LocalDateTime.parse(when).atZone(clock.zone()).toInstant();
        }
    }
}
