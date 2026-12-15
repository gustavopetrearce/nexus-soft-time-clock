package com.condor.nexussoft.timeclock.attendance.domain.port.out;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TimeClockRepositoryPort {

    /** Por el SHA-256 de la clave de su URL, de cualquier empresa: el reloj no dice cuál es la suya. */
    Optional<TimeClock> findByTokenHash(String tokenHash);

    Optional<TimeClock> find(UUID tenantId, UUID id);

    List<TimeClock> findByTenant(UUID tenantId);

    void insert(TimeClock clock, String tokenHash);

    void update(TimeClock clock);

    void replaceToken(UUID tenantId, UUID id, String tokenHash);

    void delete(UUID tenantId, UUID id);

    /** Último contacto; escribe como mucho una vez por minuto por reloj. */
    void touch(UUID id, String ip);
}
