/** Bandeja de aprobación del tiempo extra (V44). Espejo de {@code /api/v1/overtime-approvals}. */

export type OvertimeApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type OvertimeStatusFilter = OvertimeApprovalStatus | 'ALL';

export interface OvertimeApproval {
  entryRecordId: string;
  userId: string;
  employeeNumber: string;
  employeeName: string;
  workCenter: string | null;
  workDate: string;
  entryAt: string;
  exitAt: string;
  outsideMinutes: number;
  payableMinutes: number;
  status: OvertimeApprovalStatus;
  approvedMinutes: number | null;
  note: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
}

export interface OvertimeDecision {
  entryRecordIds: string[];
  decision: 'APPROVED' | 'REJECTED';
  /** Solo con un registro: aprueba menos de lo calculado. */
  approvedMinutes?: number;
  note?: string;
}
