package com.condor.nexussoft.timeclock.shared.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MexicanIdsTest {

    @Test
    void rfc_deMoralYFisica_seNormaliza() {
        assertEquals("ABC010203XY1", MexicanIds.rfc(" abc-010203-xy1 "));
        assertEquals("GODE561231GR8", MexicanIds.rfc("GODE561231GR8"));
        assertEquals("Ñ&A010203AB1", MexicanIds.rfc("ñ&a010203ab1"));
    }

    @Test
    void rfc_conFormatoInvalido_seRechaza() {
        DomainException ex = assertThrows(DomainException.class, () -> MexicanIds.rfc("AB010203XY1"));
        assertEquals("INVALID_RFC", ex.getCode());
        assertThrows(DomainException.class, () -> MexicanIds.rfc("ABCD0102031234"));
    }

    @Test
    void registroPatronal_aceptaGuionesYExigeOnceCaracteres() {
        assertEquals("Y5412345106", MexicanIds.employerRegistration("Y54-12345-10-6"));
        assertEquals("12345678901", MexicanIds.employerRegistration("12345678901"));
        DomainException ex = assertThrows(DomainException.class,
                () -> MexicanIds.employerRegistration("Y541234510"));
        assertEquals("INVALID_EMPLOYER_REGISTRATION", ex.getCode());
    }

    @Test
    void curp_valida_seNormalizaYLaInvalidaSeRechaza() {
        assertEquals("GODE561231HDFRRN09", MexicanIds.curp("gode561231hdfrrn09"));
        assertEquals("GODE561231XDFRRN09", MexicanIds.curp("GODE561231XDFRRN09"));
        DomainException ex = assertThrows(DomainException.class, () -> MexicanIds.curp("GODE561231HDFRRN0"));
        assertEquals("INVALID_CURP", ex.getCode());
        assertThrows(DomainException.class, () -> MexicanIds.curp("GODE561231ZDFRRN09"));
    }

    @Test
    void vacio_seGuardaComoNulo() {
        assertNull(MexicanIds.rfc(null));
        assertNull(MexicanIds.rfc("   "));
        assertNull(MexicanIds.curp(""));
        assertNull(MexicanIds.employerRegistration(" - "));
    }
}
