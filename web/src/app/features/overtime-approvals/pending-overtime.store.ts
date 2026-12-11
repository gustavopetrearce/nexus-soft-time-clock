import { Injectable, inject, signal } from '@angular/core';

import { OvertimeApprovalService } from './overtime-approval.service';

/** Tiempo extra pendiente de aprobar, para la cifra del menú. {@code null} = no se pinta. */
@Injectable({ providedIn: 'root' })
export class PendingOvertimeStore {
  private readonly service = inject(OvertimeApprovalService);

  readonly count = signal<number | null>(null);

  refresh(): void {
    this.service.pendingCount().subscribe({ next: (r) => this.count.set(r.pending), error: () => void 0 });
  }

  clear(): void {
    this.count.set(null);
  }
}
