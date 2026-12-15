package com.condor.nexussoft.timeclock.attendance.domain.port.out;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TimeClockRepositoryPort {

    /** Por número de serie, sin importar mayúsculas y de cualquier empresa: el reloj no dice cuál es la suya. */
    Optional<TimeClock> findBySerial(String serialNumber);

    Optional<TimeClock> find(UUID tenantId, UUID id);

    List<TimeClock> findByTenant(UUID tenantId);

    boolean serialTaken(String serialNumber, UUID exceptId);

    void insert(TimeClock clock);

    void update(TimeClock clock);

    void delete(UUID tenantId, UUID id);

    /** Último contacto; escribe como mucho una vez por minuto (el reloj consulta cada pocos segundos). */
    void touch(UUID id, String ip);
}
