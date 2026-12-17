import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/**
 * Identificadores que exige el Registro Electrónico de la Jornada (Disposición Cuarta, DOF
 * 16/12/2026). Mismos patrones que `MexicanIds` del backend, que es quien decide; aquí solo se
 * avisa antes de enviar. Se aceptan minúsculas, espacios y guiones al capturar.
 */
const RFC = /^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$/;
const EMPLOYER_REGISTRATION = /^[A-Z0-9][0-9]{10}$/;
const CURP = /^[A-Z][AEIOUX][A-Z]{2}[0-9]{6}[HMX][A-Z]{2}[B-DF-HJ-NP-TV-Z]{3}[A-Z0-9][0-9]$/;

/** Mayúsculas y sin espacios ni guiones; cadena vacía si no hay valor. */
export function normalizeMexicanId(value: string | null | undefined): string {
  return (value ?? '').replace(/[\s-]/g, '').toUpperCase();
}

function idValidator(pattern: RegExp, errorKey: string): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const value = normalizeMexicanId(control.value);
    return !value || pattern.test(value) ? null : { [errorKey]: true };
  };
}

export const rfcValidator = idValidator(RFC, 'rfc');
export const employerRegistrationValidator = idValidator(EMPLOYER_REGISTRATION, 'employerRegistration');
export const curpValidator = idValidator(CURP, 'curp');
