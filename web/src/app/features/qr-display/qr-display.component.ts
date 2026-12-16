import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoPipe } from '@jsverse/transloco';
import { toDataURL } from 'qrcode';

import { LiveQr } from '../admin/work-sites/geofence/geofence.models';
import { GeofenceService } from '../admin/work-sites/geofence/geofence.service';

/** Espera antes de reintentar cuando la pantalla pierde la red o el servidor no responde. */
const RETRY_MS = 5_000;
/** Margen tras el cambio de ventana, para no pedir el código un instante antes de que cambie. */
const REFRESH_SLACK_MS = 300;

/**
 * Pantalla pública del QR rotativo de una sede (V41), pensada para una tablet o TV fija. No inicia
 * sesión: la protege la clave de la URL. Pide el código vigente y vuelve a pedirlo justo cuando
 * cambia la ventana, usando la hora del servidor para no depender del reloj del dispositivo.
 */
@Component({
  selector: 'app-qr-display',
  standalone: true,
  imports: [MatIconModule, TranslocoPipe],
  styles: [
    `
      :host {
        display: flex; flex-direction: column; align-items: center; justify-content: center;
        min-height: 100vh; gap: var(--nx-space-3, 24px); padding: var(--nx-space-3, 24px);
        background: var(--nx-color-surface-default, #fff); text-align: center; box-sizing: border-box;
      }
      h1, p { margin: 0; }
      .qr { width: min(80vmin, 640px); aspect-ratio: 1; }
      .qr img { width: 100%; height: 100%; image-rendering: pixelated; }
      .barra { width: min(80vmin, 640px); height: 8px; border-radius: 4px; overflow: hidden;
               background: var(--nx-color-border-default, #e5e7eb); }
      .barra span { display: block; height: 100%; background: var(--nx-color-action-primary, #2563eb);
                    transition: width 1s linear; }
      .aviso { display: flex; align-items: center; gap: 8px; }
    `,
  ],
  template: `
    @if (live(); as q) {
      <h1 class="nx-text-heading-2">{{ q.workSiteName }}</h1>
      <div class="qr">
        @if (image(); as img) {
          <img [src]="img" [alt]="'qrDisplay.alt' | transloco: { site: q.workSiteName ?? '' }" />
        }
      </div>
      <div class="barra" role="progressbar" [attr.aria-valuenow]="remaining()" aria-valuemin="0"
           [attr.aria-valuemax]="q.rotationSeconds" [attr.aria-label]="'qrDisplay.changesIn' | transloco: { n: remaining() }">
        <span [style.width.%]="(remaining() / q.rotationSeconds) * 100"></span>
      </div>
      <p class="nx-text-body">{{ 'qrDisplay.changesIn' | transloco: { n: remaining() } }}</p>
      @if (offline()) {
        <p class="aviso nx-text-small" role="status"><mat-icon aria-hidden="true">wifi_off</mat-icon>{{ 'qrDisplay.reconnecting' | transloco }}</p>
      }
    } @else if (notFound()) {
      <mat-icon aria-hidden="true">link_off</mat-icon>
      <h1 class="nx-text-heading-3">{{ 'qrDisplay.notFound' | transloco }}</h1>
      <p class="nx-text-body">{{ 'qrDisplay.notFoundHint' | transloco }}</p>
    } @else {
      <p class="nx-text-body" role="status">{{ (offline() ? 'qrDisplay.reconnecting' : 'qrDisplay.loading') | transloco }}</p>
    }
  `,
})
export class QrDisplayComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly geofence = inject(GeofenceService);

  private readonly key = this.route.snapshot.paramMap.get('key') ?? '';
  /** Diferencia servidor − navegador, en ms: la ventana la marca el reloj del servidor. */
  private offsetMs = 0;
  private refreshTimer?: ReturnType<typeof setTimeout>;
  private tick?: ReturnType<typeof setInterval>;

  protected readonly live = signal<LiveQr | null>(null);
  protected readonly image = signal<string | null>(null);
  protected readonly remaining = signal(0);
  protected readonly offline = signal(false);
  protected readonly notFound = signal(false);

  ngOnInit(): void {
    this.fetch();
    this.tick = setInterval(() => this.updateRemaining(), 1_000);
  }

  ngOnDestroy(): void {
    clearTimeout(this.refreshTimer);
    clearInterval(this.tick);
  }

  private fetch(): void {
    const sentAt = Date.now();
    this.geofence.liveQr(this.key).subscribe({
      next: (q) => {
        const receivedAt = Date.now();
        // Punto medio del viaje: buena estimación de cuándo el servidor leyó su reloj.
        this.offsetMs = Date.parse(q.serverTime) - (sentAt + receivedAt) / 2;
        this.offline.set(false);
        this.notFound.set(false);
        if (q.token !== this.live()?.token) {
          void toDataURL(q.token, { width: 640, margin: 2, errorCorrectionLevel: 'M' }).then((url) => this.image.set(url));
        }
        this.live.set(q);
        this.updateRemaining();
        const wait = Date.parse(q.refreshAt) - this.serverNow() + REFRESH_SLACK_MS;
        this.schedule(Math.max(wait, REFRESH_SLACK_MS));
      },
      error: (e: HttpErrorResponse) => {
        if (e.status === 404) {
          // Clave regenerada o centro vuelto a QR fijo: no tiene sentido seguir pidiendo.
          this.live.set(null);
          this.notFound.set(true);
          return;
        }
        this.offline.set(true);
        this.schedule(RETRY_MS);
      },
    });
  }

  private schedule(ms: number): void {
    clearTimeout(this.refreshTimer);
    this.refreshTimer = setTimeout(() => this.fetch(), ms);
  }

  private serverNow(): number {
    return Date.now() + this.offsetMs;
  }

  private updateRemaining(): void {
    const q = this.live();
    if (!q) return;
    const ms = Date.parse(q.refreshAt) - this.serverNow();
    this.remaining.set(Math.max(0, Math.ceil(ms / 1_000)));
  }
}
