export type ScheduleStatus = 'ACTIVE' | 'INACTIVE';

export const SCHEDULE_STATUSES: ScheduleStatus[] = ['ACTIVE', 'INACTIVE'];

export interface Schedule {
  id: string;
  code: string;
  name: string;
  timezone?: string;
  status: ScheduleStatus;
}

export interface CreateSchedule {
  code: string;
  name: string;
  timezone?: string;
}

export interface UpdateSchedule {
  name: string;
  timezone?: string;
  status: ScheduleStatus;
}

/** Jornada legal (LFT art. 60-61, V48): con ella las extras se miden contra su máximo diario. */
export type WorkdayType = 'DIURNA' | 'NOCTURNA' | 'MIXTA';

export const WORKDAY_TYPES: WorkdayType[] = ['DIURNA', 'NOCTURNA', 'MIXTA'];

/** Días ISO de la API (java.time.DayOfWeek), de lunes a domingo. */
export const WEEKDAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;
export type Weekday = (typeof WEEKDAYS)[number];

export interface Shift {
  id: string;
  scheduleId: string;
  name: string;
  startTime: string;
  endTime: string;
  crossesMidnight: boolean;
  breakMinutes: number;
  lateToleranceMin: number;
  earlyToleranceMin: number;
  windowBeforeMin: number;
  windowAfterMin: number;
  /** V38: el turno solo admite las categorías de `allowedBreakTypeIds` (ninguna = sin descansos). */
  breaksRestricted?: boolean;
  allowedBreakTypeIds?: string[];
  workdayType?: WorkdayType | null;
}

export interface ShiftRequest {
  name: string;
  startTime: string;
  endTime: string;
  crossesMidnight?: boolean;
  breakMinutes?: number;
  lateToleranceMin?: number;
  earlyToleranceMin?: number;
  windowBeforeMin?: number;
  windowAfterMin?: number;
  breaksRestricted?: boolean;
  allowedBreakTypeIds?: string[];
  /** Nulo = sin jornada legal: las extras van contra la duración del turno. */
  workdayType?: WorkdayType | null;
}

export interface Assignment {
  id: string;
  userId: string;
  shiftId: string;
  workSiteId?: string;
  validFrom: string;
  validTo?: string;
  /** Vacío = todos los días. */
  weekdays?: Weekday[];
  everyWeeks?: number;
}

/** Edición de una asignación: el colaborador no cambia. */
export type AssignmentUpdate = Omit<AssignmentRequest, 'userId'>;

/** El mismo turno para varios colaboradores a la vez (todo o nada). */
export interface BulkAssignmentRequest extends Omit<AssignmentRequest, 'userId'> {
  userIds: string[];
}

export interface AssignmentRequest {
  userId: string;
  shiftId: string;
  workSiteId?: string;
  validFrom: string;
  validTo?: string;
  weekdays?: Weekday[];
  everyWeeks?: number;
}
