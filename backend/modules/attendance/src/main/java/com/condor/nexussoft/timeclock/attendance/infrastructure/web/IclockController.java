package com.condor.nexussoft.timeclock.attendance.infrastructure.web;

import com.condor.nexussoft.timeclock.attendance.application.ClockPushService;
import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Protocolo ADMS ("push") de relojes ZKTeco y compatibles. La ruta /iclock la fija el firmware del
 * reloj, por eso no va bajo /api. Es anónima: el reloj solo manda su número de serie
 * ({@code SN}), que debe estar dado de alta y activo, y llamar desde una IP permitida si se
 * configuraron. Respuestas en texto plano, como las espera el firmware.
 */
@RestController
@RequestMapping(path = "/iclock", produces = MediaType.TEXT_PLAIN_VALUE)
public class IclockController {

    private final ClockPushService push;

    public IclockController(ClockPushService push) {
        this.push = push;
    }

    /** Arranque: el reloj pide su configuración. Se le pide subir solo marcas, en tiempo real. */
    @GetMapping("/cdata")
    public ResponseEntity<String> handshake(@RequestParam("SN") String sn, HttpServletRequest request) {
        return withClock(sn, request, clock -> "GET OPTION FROM: " + clock.serialNumber() + "\n"
                + "ATTLOGStamp=None\nOPERLOGStamp=9999\nATTPHOTOStamp=None\n"
                + "ErrorDelay=30\nDelay=10\nTransTimes=00:00;14:05\nTransInterval=1\n"
                + "TransFlag=TransData AttLog\nRealtime=1\nEncrypt=None\n");
    }

    /** Datos del reloj. Solo interesa ATTLOG; el resto (bitácora, fotos, plantillas) se acusa y se ignora. */
    @PostMapping("/cdata")
    public ResponseEntity<String> upload(@RequestParam("SN") String sn,
                                         @RequestParam(value = "table", required = false) String table,
                                         @RequestBody(required = false) String body, HttpServletRequest request) {
        return withClock(sn, request, clock -> "ATTLOG".equalsIgnoreCase(table)
                ? "OK: " + push.receiveAttendanceLog(clock, body)
                : "OK");
    }

    /** El reloj pregunta si hay órdenes pendientes: nunca se le mandan. */
    @GetMapping("/getrequest")
    public ResponseEntity<String> commands(@RequestParam("SN") String sn, HttpServletRequest request) {
        return withClock(sn, request, clock -> "OK");
    }

    @PostMapping("/devicecmd")
    public ResponseEntity<String> commandResult(@RequestParam("SN") String sn, HttpServletRequest request) {
        return withClock(sn, request, clock -> "OK");
    }

    private ResponseEntity<String> withClock(String sn, HttpServletRequest request, Function<TimeClock, String> action) {
        Optional<TimeClock> clock = push.authorize(sn, request.getRemoteAddr());
        if (clock.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("UNKNOWN DEVICE");
        }
        TenantContext.set(clock.get().tenantId());
        try {
            return ResponseEntity.ok(action.apply(clock.get()));
        } finally {
            TenantContext.clear();
        }
    }
}
