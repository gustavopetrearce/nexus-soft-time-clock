package com.condor.nexussoft.timeclock.geofencing.infrastructure.web;

import com.condor.nexussoft.timeclock.geofencing.domain.port.in.GeofencingUseCase;
import com.condor.nexussoft.timeclock.geofencing.infrastructure.web.dto.GeofencingDtos.LiveQrResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;

/**
 * Pantalla del QR rotativo (V41). Es pública a propósito: la tablet o TV de la sede no inicia
 * sesión. La protege la clave de la URL, que el administrador del centro puede regenerar; y aun con
 * ella, el QR solo sirve dentro de la geocerca y la ventana de tiempo en que se mostró.
 */
@RestController
@RequestMapping("/api/v1/qr-display")
public class QrDisplayController {

    private final GeofencingUseCase geofencing;
    private final Clock clock;

    public QrDisplayController(GeofencingUseCase geofencing, Clock clock) {
        this.geofencing = geofencing;
        this.clock = clock;
    }

    @GetMapping("/{displayKey}")
    public ResponseEntity<LiveQrResponse> live(@PathVariable String displayKey) {
        LiveQrResponse body = LiveQrResponse.from(geofencing.liveQr(displayKey), clock.instant());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
