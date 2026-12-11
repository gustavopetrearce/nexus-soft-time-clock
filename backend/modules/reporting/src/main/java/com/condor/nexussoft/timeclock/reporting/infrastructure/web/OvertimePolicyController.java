package com.condor.nexussoft.timeclock.reporting.infrastructure.web;

import com.condor.nexussoft.timeclock.platform.tenant.TenantContext;
import com.condor.nexussoft.timeclock.reporting.application.OvertimePolicy;
import com.condor.nexussoft.timeclock.reporting.application.OvertimePolicyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reglas de tiempo extra (V43): las de la empresa y, por centro, las propias o heredadas. Es una
 * política de la empresa, así que la administra quien edita su configuración.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAuthority('company:settings')")
public class OvertimePolicyController {

    private final OvertimePolicyService service;

    public OvertimePolicyController(OvertimePolicyService service) {
        this.service = service;
    }

    public record EligibleDto(@NotNull String kind, @NotNull UUID refId, String label) {
    }

    public record OvertimePolicyDto(
            boolean exitToleranceEnabled,
            int exitToleranceMin,
            boolean roundingEnabled,
            int roundingBlockMin,
            boolean ignoreEarlyArrival,
            boolean dailyMinimumEnabled,
            int dailyMinimumMin,
            @NotNull String eligibility,
            @Size(max = 500) List<@Valid EligibleDto> eligible,
            boolean requiresApproval) {

        OvertimePolicy toPolicy() {
            return new OvertimePolicy(exitToleranceEnabled, exitToleranceMin, roundingEnabled, roundingBlockMin,
                    ignoreEarlyArrival, dailyMinimumEnabled, dailyMinimumMin, eligibility,
                    eligible == null ? List.of()
                            : eligible.stream().map(e -> new OvertimePolicy.Eligible(e.kind(), e.refId(), null)).toList(),
                    requiresApproval);
        }

        static OvertimePolicyDto from(OvertimePolicy p) {
            return new OvertimePolicyDto(p.exitToleranceEnabled(), p.exitToleranceMin(), p.roundingEnabled(),
                    p.roundingBlockMin(), p.ignoreEarlyArrival(), p.dailyMinimumEnabled(), p.dailyMinimumMin(),
                    p.eligibility(),
                    p.eligible().stream().map(e -> new EligibleDto(e.kind(), e.refId(), e.label())).toList(),
                    p.requiresApproval());
        }
    }

    /** Política de un centro: {@code inherited} = usa la de la empresa. */
    public record SiteOvertimePolicyDto(boolean inherited, OvertimePolicyDto policy) {
        static SiteOvertimePolicyDto from(OvertimePolicy.ForSite s) {
            return new SiteOvertimePolicyDto(s.inherited(), OvertimePolicyDto.from(s.policy()));
        }
    }

    @GetMapping("/overtime-policy")
    public OvertimePolicyDto company() {
        return OvertimePolicyDto.from(service.company(TenantContext.require()));
    }

    @PutMapping("/overtime-policy")
    public OvertimePolicyDto saveCompany(@Valid @RequestBody OvertimePolicyDto body) {
        return OvertimePolicyDto.from(service.saveCompany(TenantContext.require(), body.toPolicy()));
    }

    /** Búsqueda de personas, centros, turnos o proyectos para la lista de quién genera extra. */
    @GetMapping("/overtime-policy/candidates")
    public List<EligibleDto> candidates(@RequestParam String kind, @RequestParam(required = false) String q) {
        return service.candidates(TenantContext.require(), kind, q).stream()
                .map(e -> new EligibleDto(e.kind(), e.refId(), e.label())).toList();
    }

    @GetMapping("/work-sites/{workSiteId}/overtime-policy")
    public SiteOvertimePolicyDto site(@PathVariable UUID workSiteId) {
        return SiteOvertimePolicyDto.from(service.site(TenantContext.require(), workSiteId));
    }

    @PutMapping("/work-sites/{workSiteId}/overtime-policy")
    public SiteOvertimePolicyDto saveSite(@PathVariable UUID workSiteId, @Valid @RequestBody OvertimePolicyDto body) {
        return SiteOvertimePolicyDto.from(service.saveSite(TenantContext.require(), workSiteId, body.toPolicy()));
    }

    @DeleteMapping("/work-sites/{workSiteId}/overtime-policy")
    public SiteOvertimePolicyDto inherit(@PathVariable UUID workSiteId) {
        return SiteOvertimePolicyDto.from(service.inherit(TenantContext.require(), workSiteId));
    }
}
