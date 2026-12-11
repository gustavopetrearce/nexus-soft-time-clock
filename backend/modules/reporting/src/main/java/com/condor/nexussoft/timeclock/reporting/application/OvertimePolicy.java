package com.condor.nexussoft.timeclock.reporting.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Reglas de tiempo extra de una empresa o de un centro (V43). Cada regla se habilita por separado;
 * con todas apagadas y {@code eligibility = ALL} el extra es el de siempre: todo lo trabajado por
 * encima de la jornada neta del turno.
 *
 * @param eligibility quién genera extra: {@code ALL}, {@code NONE} o {@code LISTED} (solo
 *                    {@link #eligible})
 */
public record OvertimePolicy(
        boolean exitToleranceEnabled,
        int exitToleranceMin,
        boolean roundingEnabled,
        int roundingBlockMin,
        boolean ignoreEarlyArrival,
        boolean dailyMinimumEnabled,
        int dailyMinimumMin,
        String eligibility,
        List<Eligible> eligible,
        /** Cada extra debe aprobarlo un supervisor antes de pagarse (V44). */
        boolean requiresApproval) {

    public static final Set<String> ELIGIBILITIES = Set.of("ALL", "NONE", "LISTED");
    public static final Set<String> KINDS = Set.of("USER", "WORK_SITE", "SHIFT", "PROJECT");
    public static final Set<Integer> BLOCKS = Set.of(15, 30, 60);

    /** Sin política guardada: todo apagado y todos elegibles. */
    public static final OvertimePolicy DEFAULT =
            new OvertimePolicy(false, 30, false, 30, false, false, 30, "ALL", List.of(), false);

    public OvertimePolicy {
        eligible = eligible == null ? List.of() : List.copyOf(eligible);
    }

    /** Sin aprobación del supervisor. */
    public OvertimePolicy(boolean exitToleranceEnabled, int exitToleranceMin, boolean roundingEnabled,
                          int roundingBlockMin, boolean ignoreEarlyArrival, boolean dailyMinimumEnabled,
                          int dailyMinimumMin, String eligibility, List<Eligible> eligible) {
        this(exitToleranceEnabled, exitToleranceMin, roundingEnabled, roundingBlockMin, ignoreEarlyArrival,
                dailyMinimumEnabled, dailyMinimumMin, eligibility, eligible, false);
    }

    /** Persona, centro, turno o proyecto que genera extra. {@code label} solo viaja en la respuesta. */
    public record Eligible(String kind, UUID refId, String label) {
    }

    /** Política de un centro: la propia, o la de la empresa si {@code inherited}. */
    public record ForSite(boolean inherited, OvertimePolicy policy) {
    }
}
