package com.condor.nexussoft.timeclock.scheduling.domain.port.out;

import java.util.Set;
import java.util.Map;
import java.util.Collection;
import java.util.UUID;

/** Pertenencia de usuarios y centros al tenant: no se asignan turnos con datos de otra empresa. */
public interface TenantDirectoryPort {

    boolean isTenantUser(UUID tenantId, UUID userId);

    boolean isTenantWorkSite(UUID tenantId, UUID workSiteId);

    /** Cuáles de esos ids son usuarios del tenant (una sola consulta). */
    Set<UUID> tenantUsers(UUID tenantId, Collection<UUID> userIds);

    /** Nombres para mensajes ("Ada Lovelace"), por id. */
    Map<UUID, String> userNames(UUID tenantId, Collection<UUID> userIds);
}
