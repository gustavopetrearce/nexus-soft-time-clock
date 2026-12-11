import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../../../environments/environment';
import { Geofence, GeofenceRequest, LiveQr, QrPolicy, QrRequest, QrToken } from './geofence.models';

/** Geocercas y QR firmado por centro (RF-10, RF-14). Requiere {@code geofence:manage}. */
@Injectable({ providedIn: 'root' })
export class GeofenceService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/work-sites`;

  get(workSiteId: string): Observable<Geofence> {
    return this.http.get<Geofence>(`${this.base}/${workSiteId}/geofence`);
  }

  upsert(workSiteId: string, request: GeofenceRequest): Observable<Geofence> {
    return this.http.put<Geofence>(`${this.base}/${workSiteId}/geofence`, request);
  }

  generateQr(workSiteId: string, request?: QrRequest): Observable<QrToken> {
    return this.http.post<QrToken>(`${this.base}/${workSiteId}/qr`, request ?? {});
  }

  qrPolicy(workSiteId: string): Observable<QrPolicy> {
    return this.http.get<QrPolicy>(`${this.base}/${workSiteId}/qr-policy`);
  }

  /** `rotationSeconds` nulo vuelve el centro a QR fijo. */
  updateQrPolicy(workSiteId: string, rotationSeconds: number | null): Observable<QrPolicy> {
    return this.http.put<QrPolicy>(`${this.base}/${workSiteId}/qr-policy`, { rotationSeconds });
  }

  /** Nueva clave de pantalla: la URL anterior deja de mostrar el QR. */
  regenerateDisplayKey(workSiteId: string): Observable<QrPolicy> {
    return this.http.post<QrPolicy>(`${this.base}/${workSiteId}/qr-policy/display-key`, {});
  }

  /** QR vigente de la pantalla pública de la sede (sin sesión). */
  liveQr(displayKey: string): Observable<LiveQr> {
    return this.http.get<LiveQr>(`${environment.apiBaseUrl}/qr-display/${encodeURIComponent(displayKey)}`);
  }
}
