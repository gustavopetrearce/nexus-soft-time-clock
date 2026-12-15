package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.RegisterExternalAttendanceUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.RegisterExternalAttendanceUseCase.ExternalAttendanceCommand;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.TimeClockRepositoryPort;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Marcas que empuja un reloj ZKTeco por ADMS (tabla ATTLOG). Cada línea es
 * {@code PIN \t AAAA-MM-DD HH:MM:SS \t estado \t verificación ...}: el PIN es el código de empleado y
 * la hora es local del reloj, sin desfase (se interpreta en la zona del centro).
 *
 * <p>Cada línea se registra en su propia transacción (por el proxy de {@code registerFromClock}): una
 * mala no tumba a las demás. Todas se dan por recibidas aunque se rechacen, porque si no el reloj
 * las reenviaría sin fin; el rechazo queda registrado y abre su incidencia como cualquier marca. El
 * {@code operationUuid} se deriva del reloj, el PIN y la hora: un reenvío no duplica.</p>
 */
@Service
public class ClockPushService {

    private static final Logger log = LoggerFactory.getLogger(ClockPushService.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TimeClockRepositoryPort clocks;
    private final RegisterExternalAttendanceUseCase attendance;

    public ClockPushService(TimeClockRepositoryPort clocks, RegisterExternalAttendanceUseCase attendance) {
        this.clocks = clocks;
        this.attendance = attendance;
    }

    /** El reloj si está registrado, activo y llama desde una IP permitida; anota el contacto. */
    public Optional<TimeClock> authorize(String serialNumber, String ip) {
        if (serialNumber == null || serialNumber.isBlank()) {
            return Optional.empty();
        }
        Optional<TimeClock> clock = clocks.findBySerial(serialNumber.trim())
                .filter(TimeClock::active)
                .filter(c -> c.acceptsIp(ip));
        clock.ifPresentOrElse(c -> clocks.touch(c.id(), ip),
                () -> log.warn("Reloj rechazado: serie {} desde {}", serialNumber, ip));
        return clock;
    }

    /** Registra las líneas de ATTLOG en orden cronológico; devuelve cuántas recibió. */
    public int receiveAttendanceLog(TimeClock clock, String body) {
        List<Line> lines = body == null ? List.of() : body.lines()
                .map(String::strip)
                .filter(l -> !l.isEmpty())
                .map(l -> parse(clock, l))
                .toList();
        lines.stream().filter(l -> l.cmd() != null)
                .sorted(Comparator.comparing(l -> l.cmd().eventTime()))
                .forEach(l -> register(clock, l.cmd()));
        return lines.size();
    }

    private record Line(ExternalAttendanceCommand cmd) {
    }

    private Line parse(TimeClock clock, String raw) {
        String[] f = raw.split("\t");
        try {
            String pin = f[0].trim();
            String when = f[1].trim();
            Instant at = LocalDateTime.parse(when, TIME).atZone(clock.zone()).toInstant();
            // Solo las teclas de descanso fijan el tipo; entrada/salida se deducen de la jornada.
            String type = f.length > 2 ? switch (f[2].trim()) {
                case "2" -> "INICIO_DESCANSO";
                case "3" -> "FIN_DESCANSO";
                default -> null;
            } : null;
            UUID op = UUID.nameUUIDFromBytes(("zk|" + clock.serialNumber().toUpperCase(Locale.ROOT) + "|" + pin + "|" + when)
                    .getBytes(StandardCharsets.UTF_8));
            return new Line(new ExternalAttendanceCommand(op, pin, clock.workSiteId(), type, at));
        } catch (ArrayIndexOutOfBoundsException | DateTimeParseException e) {
            log.warn("Reloj {}: línea ATTLOG ilegible, se descarta", clock.serialNumber());
            return new Line(null);
        }
    }

    private void register(TimeClock clock, ExternalAttendanceCommand cmd) {
        try {
            attendance.registerFromClock(clock.tenantId(), clock.id(), cmd);
        } catch (RuntimeException e) {
            // PIN que no existe, colaborador inactivo, hora fuera de rango (>72 h sin conexión)...
            log.warn("Reloj {}: marca no registrada ({})", clock.serialNumber(), e.getMessage());
        }
    }
}
