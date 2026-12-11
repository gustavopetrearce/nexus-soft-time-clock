package com.condor.nexussoft.timeclock.reporting.infrastructure.web;

import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeApprovalRow;
import com.condor.nexussoft.timeclock.reporting.application.OvertimeApprovalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Bandeja de aprobación del tiempo extra (V44). */
@RestController
@RequestMapping("/api/v1/overtime-approvals")
@PreAuthorize("hasAuthority('overtime:approve')")
public class OvertimeApprovalController {

    private final OvertimeApprovalService service;

    public OvertimeApprovalController(OvertimeApprovalService service) {
        this.service = service;
    }

    public record DecisionRequest(
            @NotEmpty @Size(max = 200) List<@NotNull UUID> entryRecordIds,
            @NotNull String decision,
            Integer approvedMinutes,
            @Size(max = 500) String note) {
    }

    public record PendingCount(int pending) {
    }

    /** {@code from}/{@code to} en {@code yyyy-MM-dd}; por defecto, los últimos 30 días. */
    @GetMapping
    public List<OvertimeApprovalRow> list(@RequestParam(required = false) String from,
                                          @RequestParam(required = false) String to,
                                          @RequestParam(required = false) String status) {
        LocalDate toDate = to != null && !to.isBlank() ? LocalDate.parse(to) : LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDate = from != null && !from.isBlank() ? LocalDate.parse(from) : toDate.minusDays(30);
        return service.list(TenantContext.require(), currentUserId(), fromDate, toDate, status);
    }

    @GetMapping("/pending-count")
    public PendingCount pendingCount() {
        return new PendingCount(service.pendingCount(TenantContext.require(), currentUserId()));
    }

    @PostMapping("/decide")
    public List<OvertimeApprovalRow> decide(@Valid @RequestBody DecisionRequest body) {
        return service.decide(TenantContext.require(), currentUserId(), body.entryRecordIds(), body.decision(),
                body.approvedMinutes(), body.note());
    }

    /** El subject del JWT (nombre de la autenticación) es el id de usuario. */
    private UUID currentUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
