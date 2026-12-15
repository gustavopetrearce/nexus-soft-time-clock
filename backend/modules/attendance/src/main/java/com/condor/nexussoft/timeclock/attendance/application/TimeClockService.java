package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.TimeClockUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.TimeClockRepositoryPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.WorkSitePolicyPort;
import com.condor.nexussoft.timeclock.shared.domain.ConflictException;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TimeClockService implements TimeClockUseCase {

    /** IPv4 o IPv6 literal; sin rangos (CIDR). */
    private static final Pattern IP = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private final TimeClockRepositoryPort clocks;
    private final WorkSitePolicyPort sites;

    public TimeClockService(TimeClockRepositoryPort clocks, WorkSitePolicyPort sites) {
        this.clocks = clocks;
        this.sites = sites;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TimeClock> list(UUID tenantId) {
        return clocks.findByTenant(tenantId);
    }

    @Override
    @Transactional
    public TimeClock create(UUID tenantId, ClockData d) {
        check(tenantId, d, null);
        UUID id = UUID.randomUUID();
        clocks.insert(new TimeClock(id, tenantId, d.serialNumber().trim(), d.name().trim(), d.workSiteId(),
                ips(d), d.active(), null, null, null));
        return clocks.find(tenantId, id).orElseThrow();
    }

    @Override
    @Transactional
    public TimeClock update(UUID tenantId, UUID id, ClockData d) {
        TimeClock current = require(tenantId, id);
        check(tenantId, d, id);
        clocks.update(new TimeClock(id, tenantId, d.serialNumber().trim(), d.name().trim(), d.workSiteId(), ips(d),
                d.active(), current.lastSeenAt(), current.lastIp(), null));
        return require(tenantId, id);
    }

    @Override
    @Transactional
    public void delete(UUID tenantId, UUID id) {
        require(tenantId, id);
        clocks.delete(tenantId, id);
    }

    private TimeClock require(UUID tenantId, UUID id) {
        return clocks.find(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Reloj", id));
    }

    private void check(UUID tenantId, ClockData d, UUID exceptId) {
        if (!sites.isActive(tenantId, d.workSiteId())) {
            throw new DomainException("WORK_SITE_NOT_FOUND", "El centro de trabajo no existe o no está activo.");
        }
        for (String ip : ips(d)) {
            if (!IP.matcher(ip).matches()) {
                throw new DomainException("TIME_CLOCK_INVALID_IP", "IP no válida: " + ip + ".");
            }
        }
        // Único entre todas las empresas: el reloj solo manda su número de serie.
        if (clocks.serialTaken(d.serialNumber().trim(), exceptId)) {
            throw new ConflictException("TIME_CLOCK_SERIAL_TAKEN", "Ese número de serie ya está registrado.");
        }
    }

    private static List<String> ips(ClockData d) {
        return d.allowedIps() == null ? List.of()
                : d.allowedIps().stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
    }
}
