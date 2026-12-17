package com.condor.nexussoft.timeclock.shared.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normaliza y valida los identificadores mexicanos que exige el Registro Electrónico de la Jornada
 * (Disposición Cuarta, DOF 16/12/2026): RFC y registro patronal de la empresa, CURP del colaborador.
 * Solo revisa el formato; no consulta al SAT, al IMSS ni a RENAPO. Los mismos patrones están en los
 * CHECK de V52.
 */
public final class MexicanIds {

    private static final Pattern RFC = Pattern.compile("^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$");
    private static final Pattern EMPLOYER_REGISTRATION = Pattern.compile("^[A-Z0-9][0-9]{10}$");
    private static final Pattern CURP = Pattern.compile(
            "^[A-Z][AEIOUX][A-Z]{2}[0-9]{6}[HMX][A-Z]{2}[B-DF-HJ-NP-TV-Z]{3}[A-Z0-9][0-9]$");

    private MexicanIds() {
    }

    /** RFC en mayúsculas y sin separadores; {@code null} si viene vacío. */
    public static String rfc(String value) {
        return check(value, RFC, "INVALID_RFC", "El RFC no tiene un formato válido (12 o 13 caracteres).");
    }

    /** Registro patronal IMSS de 11 caracteres; acepta guiones y espacios al capturarlo. */
    public static String employerRegistration(String value) {
        return check(value, EMPLOYER_REGISTRATION, "INVALID_EMPLOYER_REGISTRATION",
                "El registro patronal debe tener 11 caracteres: una letra o dígito y 10 dígitos.");
    }

    /** CURP de 18 caracteres. */
    public static String curp(String value) {
        return check(value, CURP, "INVALID_CURP", "La CURP no tiene un formato válido (18 caracteres).");
    }

    private static String check(String value, Pattern pattern, String code, String message) {
        if (value == null) return null;
        String normalized = value.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) return null;
        if (!pattern.matcher(normalized).matches()) throw new DomainException(code, message);
        return normalized;
    }
}
