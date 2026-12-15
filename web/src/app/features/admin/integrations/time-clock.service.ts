import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../../environments/environment';

/** Reloj checador físico (V49). Requiere {@code integration:manage}. */
export interface TimeClock {
  id: string;
  name: string;
  workSiteId: string;
  allowedIps: string[];
  active: boolean;
  lastSeenAt: string | null;
  lastIp: string | null;
}

export type TimeClockRequest = Pick<TimeClock, 'name' | 'workSiteId' | 'allowedIps' | 'active'>;

/** `eventPath`: ruta con la clave del reloj; solo llega al crearlo o renovar su clave. */
export interface TimeClockWithPath {
  clock: TimeClock;
  eventPath: string;
}

@Injectable({ providedIn: 'root' })
export class TimeClockService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/time-clocks`;

  list(): Observable<TimeClock[]> {
    return this.http.get<TimeClock[]>(this.base);
  }

  create(r: TimeClockRequest): Observable<TimeClockWithPath> {
    return this.http.post<TimeClockWithPath>(this.base, r);
  }

  rotateToken(id: string): Observable<TimeClockWithPath> {
    return this.http.post<TimeClockWithPath>(`${this.base}/${id}/rotate-token`, null);
  }

  update(id: string, r: TimeClockRequest): Observable<TimeClock> {
    return this.http.put<TimeClock>(`${this.base}/${id}`, r);
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`);
  }
}
