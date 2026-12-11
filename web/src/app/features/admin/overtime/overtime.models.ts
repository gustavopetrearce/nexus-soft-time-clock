/** Reglas de tiempo extra (V43). Espejo de {@code /api/v1/overtime-policy}. */

export type OvertimeEligibility = 'ALL' | 'NONE' | 'LISTED';
export type EligibleKind = 'USER' | 'WORK_SITE' | 'SHIFT' | 'PROJECT';

export const ELIGIBLE_KINDS: readonly EligibleKind[] = ['USER', 'WORK_SITE', 'SHIFT', 'PROJECT'];
export const ROUNDING_BLOCKS: readonly number[] = [15, 30, 60];

/** Persona, centro, turno o proyecto que genera extra. {@code label} solo llega del servidor. */
export interface OvertimeEligible {
  kind: EligibleKind;
  refId: string;
  label?: string;
}

export interface OvertimePolicy {
  exitToleranceEnabled: boolean;
  exitToleranceMin: number;
  roundingEnabled: boolean;
  roundingBlockMin: number;
  ignoreEarlyArrival: boolean;
  dailyMinimumEnabled: boolean;
  dailyMinimumMin: number;
  eligibility: OvertimeEligibility;
  eligible: OvertimeEligible[];
  /** Cada extra debe aprobarlo un supervisor antes de pagarse (V44). */
  requiresApproval: boolean;
}

/** Política de un centro: {@code inherited} = usa la de la empresa. */
export interface SiteOvertimePolicy {
  inherited: boolean;
  policy: OvertimePolicy;
}
