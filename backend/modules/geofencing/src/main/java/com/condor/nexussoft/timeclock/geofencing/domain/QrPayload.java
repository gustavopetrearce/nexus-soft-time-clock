package com.condor.nexussoft.timeclock.geofencing.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Contenido firmado de un QR.
 *
 * <p>{@code workSiteId} nulo identifica un <b>QR de empresa</b>: el cartel no pertenece a ningún
 * centro y habilita el camino de registro sin geocerca (RF-15, camino opcional). Un QR de centro
 * lleva siempre su identificador.</p>
 *
 * <p>Un <b>QR rotativo</b> (V41) lleva en el nonce el inicio de su ventana firmado por el servidor:
 * {@code rot~<epochSegundos>~<segundosDeRotación>}. Ir dentro del nonce, y no en un campo nuevo,
 * mantiene el cuerpo en cuatro campos, de modo que las apps ya instaladas —que leen el centro del
 * segundo campo y rechazan cualquier otro número de campos— lo aceptan sin actualizarse. El carácter
 * {@code ~} no existe en base64url, así que un nonce aleatorio nunca se confunde con uno rotativo.</p>
 */
public record QrPayload(UUID tenantId, UUID workSiteId, String nonce, Instant expiresAt) {

    private static final String ROTATING_PREFIX = "rot~";

    /** {@code true} si el QR no está atado a ningún centro de trabajo. */
    public boolean isCompanyWide() {
        return workSiteId == null;
    }

    /** Nonce de la ventana que empieza en {@code windowStart} para una rotación de {@code seconds}. */
    public static String rotatingNonce(Instant windowStart, int seconds) {
        return ROTATING_PREFIX + windowStart.getEpochSecond() + "~" + seconds;
    }

    /** {@code true} si es un QR rotativo bien formado. */
    public boolean isRotating() {
        return window().isPresent();
    }

    /** Inicio de la ventana firmada de un QR rotativo; vacío en un QR fijo. */
    public Optional<Instant> issuedAt() {
        return window().map(w -> w.start);
    }

    private Optional<Window> window() {
        if (nonce == null || !nonce.startsWith(ROTATING_PREFIX)) {
            return Optional.empty();
        }
        String[] parts = nonce.substring(ROTATING_PREFIX.length()).split("~", -1);
        if (parts.length != 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Window(Instant.ofEpochSecond(Long.parseLong(parts[0])),
                    Integer.parseInt(parts[1])));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private record Window(Instant start, int seconds) {
    }
}
