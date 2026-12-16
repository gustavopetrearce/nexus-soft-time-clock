package com.condor.nexussoft.timeclock.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** El bloqueo por intentos fallidos (RN-40) dura lo configurado y después deja entrar. */
class UserLockTest {

    private static final Instant T0 = Instant.parse("2026-12-15T18:00:00Z");
    private static final Duration LOCK = Duration.ofMinutes(15);

    @Test
    void alQuintoFalloSeBloquea_yAlVencerVuelveAEntrarConTodosSusIntentos() {
        User u = new User(UUID.randomUUID(), UUID.randomUUID(), false, Email.of("ana@gmail.com"), "hash",
                "Ana", "Pérez", UserStatus.ACTIVE, 0, null, Set.of());
        for (int i = 0; i < 5; i++) u.registerFailedLogin(5, LOCK, T0);
        assertThat(u.isLocked(T0.plusSeconds(60))).isTrue();
        assertThat(u.canAuthenticate(T0.plusSeconds(60))).isFalse();

        Instant later = T0.plus(LOCK).plusSeconds(1);
        assertThat(u.isLocked(later)).isFalse();
        assertThat(u.canAuthenticate(later)).isTrue();

        // Un fallo tras el vencimiento no vuelve a bloquear de inmediato.
        u.registerFailedLogin(5, LOCK, later);
        assertThat(u.isLocked(later)).isFalse();
        assertThat(u.canAuthenticate(later)).isTrue();
    }

    @Test
    void unaCuentaInactivaNoEntra() {
        User u = new User(UUID.randomUUID(), UUID.randomUUID(), false, Email.of("ana@gmail.com"), "hash",
                "Ana", "Pérez", UserStatus.INACTIVE, 0, null, Set.of());
        assertThat(u.canAuthenticate(T0)).isFalse();
    }
}
