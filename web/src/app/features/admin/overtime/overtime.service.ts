import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../../environments/environment';
import { EligibleKind, OvertimeEligible, OvertimePolicy, SiteOvertimePolicy } from './overtime.models';

/** Cliente REST de las reglas de tiempo extra (V43). Requiere {@code company:settings}. */
@Injectable({ providedIn: 'root' })
export class OvertimeService {
  private readonly http = inject(HttpClient);
  private readonly base = environment.apiBaseUrl;

  company(): Observable<OvertimePolicy> {
    return this.http.get<OvertimePolicy>(`${this.base}/overtime-policy`);
  }

  saveCompany(policy: OvertimePolicy): Observable<OvertimePolicy> {
    return this.http.put<OvertimePolicy>(`${this.base}/overtime-policy`, policy);
  }

  site(workSiteId: string): Observable<SiteOvertimePolicy> {
    return this.http.get<SiteOvertimePolicy>(`${this.base}/work-sites/${workSiteId}/overtime-policy`);
  }

  saveSite(workSiteId: string, policy: OvertimePolicy): Observable<SiteOvertimePolicy> {
    return this.http.put<SiteOvertimePolicy>(`${this.base}/work-sites/${workSiteId}/overtime-policy`, policy);
  }

  /** El centro vuelve a usar las reglas de la empresa. */
  inherit(workSiteId: string): Observable<SiteOvertimePolicy> {
    return this.http.delete<SiteOvertimePolicy>(`${this.base}/work-sites/${workSiteId}/overtime-policy`);
  }

  candidates(kind: EligibleKind, q: string): Observable<OvertimeEligible[]> {
    const params = new HttpParams().set('kind', kind).set('q', q);
    return this.http.get<OvertimeEligible[]>(`${this.base}/overtime-policy/candidates`, { params });
  }
}
