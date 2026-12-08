package com.condor.nexussoft.timeclock.identity.domain.event;

import java.util.UUID;

/**
 * Alta de un usuario con su contraseña inicial en claro, para el correo de bienvenida.
 *
 * <p>Evento EN MEMORIA (ApplicationEventPublisher), a propósito fuera del Transactional Outbox:
 * el outbox persiste el evento en la base y la contraseña en claro nunca debe guardarse.
 */
public record UserCreatedWithPassword(UUID tenantId, UUID userId, String email, String firstName,
                                      String password) {

    @Override
    public String toString() {
        // Que un log del evento nunca imprima la contraseña.
        return "UserCreatedWithPassword[tenantId=" + tenantId + ", userId=" + userId + ", email=" + email + "]";
    }
}
