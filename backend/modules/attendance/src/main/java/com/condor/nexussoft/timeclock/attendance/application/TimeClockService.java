package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.TimeClockUseCase;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.TimeClockRepositoryPort;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.WorkSitePolicyPort;
import com.condor.nexussoft.timeclock.shared.domain.DomainException;
import com.condor.nexussoft.timeclock.shared.domain.ResourceNotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TimeClockService implements TimeClockUseCase {

    /** IPv4 o IPv6 literal; sin rangos (CIDR). */
    private static final Pattern IP = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TimeClockRepositoryPort clocks;
    private final WorkSitePolicyPort sites;

    public TimeClockService(TimeClockRepositoryPort clocks, WorkSitePolicyPort sites) {
        this.clocks = clocks;
        this.sites = sites;
    }

    /** SHA-256 hex: lo único que se guarda de la clave. */
    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<TimeClock> list(UUID tenantId) {
        return clocks.findByTenant(tenantId);
    }

    @Override
    @Transactional
    public WithToken create(UUID tenantId, ClockData d) {
        check(tenantId, d);
        UUID id = UUID.randomUUID();
        String token = newToken();
        clocks.insert(new TimeClock(id, tenantId, d.name().trim(), d.workSiteId(), ips(d), d.active(), null, null, null),
                hash(token));
        return new WithToken(require(tenantId, id), token);
    }

    @Override
    @Transactional
    public TimeClock update(UUID tenantId, UUID id, ClockData d) {
        TimeClock current = require(tenantId, id);
        check(tenantId, d);
        clocks.update(new TimeClock(id, tenantId, d.name().trim(), d.workSiteId(), ips(d), d.active(),
                current.lastSeenAt(), current.lastIp(), null));
        return require(tenantId, id);
    }

    @Override
    @Transactional
    public WithToken rotateToken(UUID tenantId, UUID id) {
        require(tenantId, id);
        String token = newToken();
        clocks.replaceToken(tenantId, id, hash(token));
        return new WithToken(require(tenantId, id), token);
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

    private void check(UUID tenantId, ClockData d) {
        if (!sites.isActive(tenantId, d.workSiteId())) {
            throw new DomainException("WORK_SITE_NOT_FOUND", "El centro de trabajo no existe o no está activo.");
        }
        for (String ip : ips(d)) {
            if (!IP.matcher(ip).matches()) {
                throw new DomainException("TIME_CLOCK_INVALID_IP", "IP no válida: " + ip + ".");
            }
        }
    }

    /** 32 bytes aleatorios en base64url (43 caracteres, válidos en una ruta). */
    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static List<String> ips(ClockData d) {
        return d.allowedIps() == null ? List.of()
                : d.allowedIps().stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
    }
}
