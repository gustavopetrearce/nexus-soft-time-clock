package com.condor.nexussoft.timeclock.notifications.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A quién avisar: usuarios activos de la empresa con un permiso, y datos para redactar el aviso. */
public interface RecipientDirectoryPort {

    /**
     * Usuarios activos de la empresa con el permiso. Si {@code workSiteId} no es nulo, los que tienen
     * ámbito de centros (RN-33) solo cuentan si ese centro está en su ámbito. {@code excludeUserId} es el
     * colaborador del aviso: no se le avisa a él y, si tiene departamento (V46), solo cuenta su
     * supervisor o quien administra departamentos.
     */
    List<UUID> holdersOf(UUID tenantId, String permission, UUID workSiteId, UUID excludeUserId);

    Optional<String> displayName(UUID tenantId, UUID userId);

    /** Centro de un registro de asistencia. */
    Optional<UUID> workSiteOfRecord(UUID tenantId, UUID attendanceId);
}
