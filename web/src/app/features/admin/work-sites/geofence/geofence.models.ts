export interface Geofence {
  workSiteId: string;
  latitude: number;
  longitude: number;
  radiusM: number;
  active: boolean;
}

export interface GeofenceRequest {
  latitude: number;
  longitude: number;
  radiusM: number;
}

/** Si se envía `expiresAt`, tiene prioridad sobre `ttlMinutes` (vigencia por fecha exacta). */
export interface QrRequest {
  ttlMinutes?: number;
  expiresAt?: string;
}

export interface QrToken {
  token: string;
  expiresAt: string;
}

/** Política de QR del centro (V41). `rotationSeconds` nulo = QR fijo, el valor por defecto. */
export interface QrPolicy {
  workSiteId: string;
  mode: 'STATIC' | 'ROTATING';
  rotationSeconds: number | null;
  /** Secreto de la URL de la pantalla; solo lo ve quien administra el centro. */
  displayKey: string | null;
}

/** QR vigente de una pantalla rotativa. `serverTime` permite corregir el reloj del navegador. */
export interface LiveQr {
  token: string;
  expiresAt: string;
  refreshAt: string;
  rotationSeconds: number;
  workSiteId: string;
  workSiteName: string | null;
  serverTime: string;
}
