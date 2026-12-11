import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../environments/environment';
import { OvertimeApproval, OvertimeDecision, OvertimeStatusFilter } from './overtime-approval.models';

/** Cliente REST de la bandeja de tiempo extra (V44). Requiere {@code overtime:approve}. */
@Injectable({ providedIn: 'root' })
export class OvertimeApprovalService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/overtime-approvals`;

  list(from: string, to: string, status: OvertimeStatusFilter): Observable<OvertimeApproval[]> {
    const params = new HttpParams().set('from', from).set('to', to).set('status', status);
    return this.http.get<OvertimeApproval[]>(this.base, { params });
  }

  pendingCount(): Observable<{ pending: number }> {
    return this.http.get<{ pending: number }>(`${this.base}/pending-count`);
  }

  decide(decision: OvertimeDecision): Observable<OvertimeApproval[]> {
    return this.http.post<OvertimeApproval[]>(`${this.base}/decide`, decision);
  }
}
