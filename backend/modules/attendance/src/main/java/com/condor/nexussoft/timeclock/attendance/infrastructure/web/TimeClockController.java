package com.condor.nexussoft.timeclock.attendance.infrastructure.web;

import com.condor.nexussoft.timeclock.attendance.domain.TimeClock;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.TimeClockUseCase;
import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Relojes físicos de la empresa (V49). Mismo permiso que las credenciales de sistemas externos. */
@RestController
@RequestMapping("/api/v1/time-clocks")
@PreAuthorize("hasAuthority('integration:manage')")
public class TimeClockController {

    public record ClockRequest(@NotBlank @Size(max = 120) String name, @NotNull UUID workSiteId,
                               @Size(max = 20) List<@Size(max = 45) String> allowedIps, Boolean active) {
        TimeClockUseCase.ClockData toData() {
            return new TimeClockUseCase.ClockData(name, workSiteId, allowedIps, active == null || active);
        }
    }

    public record ClockResponse(UUID id, String name, UUID workSiteId, List<String> allowedIps, boolean active,
                                Instant lastSeenAt, String lastIp) {
        static ClockResponse from(TimeClock c) {
            return new ClockResponse(c.id(), c.name(), c.workSiteId(), c.allowedIps(), c.active(), c.lastSeenAt(),
                    c.lastIp());
        }
    }

    /** {@code eventPath}: ruta que se configura en el reloj; solo se muestra al crear o renovar la clave. */
    public record ClockWithPath(ClockResponse clock, String eventPath) {
        static ClockWithPath from(TimeClockUseCase.WithToken w) {
            return new ClockWithPath(ClockResponse.from(w.clock()), "/api/v1/clock-events/" + w.token());
        }
    }

    private final TimeClockUseCase clocks;

    public TimeClockController(TimeClockUseCase clocks) {
        this.clocks = clocks;
    }

    @GetMapping
    public List<ClockResponse> list() {
        return clocks.list(TenantContext.require()).stream().map(ClockResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClockWithPath create(@Valid @RequestBody ClockRequest r) {
        return ClockWithPath.from(clocks.create(TenantContext.require(), r.toData()));
    }

    @PostMapping("/{id}/rotate-token")
    public ClockWithPath rotateToken(@PathVariable UUID id) {
        return ClockWithPath.from(clocks.rotateToken(TenantContext.require(), id));
    }

    @PutMapping("/{id}")
    public ClockResponse update(@PathVariable UUID id, @Valid @RequestBody ClockRequest r) {
        return ClockResponse.from(clocks.update(TenantContext.require(), id, r.toData()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        clocks.delete(TenantContext.require(), id);
    }
}
