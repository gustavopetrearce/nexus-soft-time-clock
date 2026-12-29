package com.condor.nexussoft.timeclock.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Versiones de la app móvil publicadas en cada tienda. La app las compara con la suya al abrir para
 * avisar que hay una nueva o exigirla. Es público: se consulta antes de iniciar sesión.
 */
@RestController
@RequestMapping("/api/v1")
@EnableConfigurationProperties(AppVersionController.AppVersions.class)
public class AppVersionController {

    private final AppVersions versions;

    public AppVersionController(AppVersions versions) {
        this.versions = versions;
    }

    @GetMapping("/app-version")
    public AppVersions appVersion() {
        return versions;
    }

    @ConfigurationProperties("app-version")
    public record AppVersions(Store android, Store ios) {
    }

    /**
     * @param latest  versión publicada; vacía = sin aviso.
     * @param minimum versión más antigua admitida; vacía = ninguna se bloquea.
     * @param url     ficha de la app en la tienda.
     */
    public record Store(String latest, String minimum, String url) {
    }
}
