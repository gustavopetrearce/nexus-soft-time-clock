import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ConfirmDialogComponent } from '../../../../core/ui/confirm-dialog.component';
import { NotificationService } from '../../../../core/ui/notification.service';
import { QrPolicy } from './geofence.models';
import { GeofenceService } from './geofence.service';

type QrMode = 'STATIC' | 'ROTATING';

/** Intervalos ofrecidos. El backend admite de 10 a 300 segundos. */
export const ROTATION_OPTIONS = [15, 30, 60, 120] as const;

/**
 * QR rotativo del centro (V41). Es opcional: por defecto el centro usa su QR fijo de siempre. Al
 * activarlo, el QR cambia solo cada N segundos en una pantalla de la sede (tablet o TV) que abre
 * la URL de esta tarjeta, y el QR fijo impreso deja de servir en este centro.
 */
@Component({
  selector: 'app-qr-rotation-card',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    TranslocoPipe,
  ],
  styles: [
    `
      h2, p { margin: var(--nx-space-0); }
      form { display: flex; flex-direction: column; align-items: flex-start; gap: var(--nx-space-gap-related); }
      mat-form-field { width: 100%; }
      .nx-url { word-break: break-all; font-family: var(--nx-font-family-mono, monospace); }
      .nx-fila-botones { display: flex; flex-wrap: wrap; gap: var(--nx-space-gap-inline); }
    `,
  ],
  template: `
    <section class="nx-panel" [attr.aria-label]="'qrRotation.title' | transloco">
      <h2 class="nx-text-heading-4">{{ 'qrRotation.title' | transloco }}</h2>
      <p class="nx-text-small nx-sec">{{ 'qrRotation.text' | transloco }}</p>

      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-button-toggle-group formControlName="mode" [attr.aria-label]="'qrRotation.title' | transloco">
          <mat-button-toggle value="STATIC">{{ 'qrRotation.static' | transloco }}</mat-button-toggle>
          <mat-button-toggle value="ROTATING">{{ 'qrRotation.rotating' | transloco }}</mat-button-toggle>
        </mat-button-toggle-group>
        @if (form.controls.mode.value === 'ROTATING') {
          <mat-form-field appearance="outline">
            <mat-label>{{ 'qrRotation.every' | transloco }}</mat-label>
            <mat-select formControlName="rotationSeconds">
              @for (s of options; track s) {
                <mat-option [value]="s">{{ 'qrRotation.seconds' | transloco: { n: s } }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ 'qrRotation.everyHint' | transloco }}</mat-hint>
          </mat-form-field>
        }
        @if (!draft()) {
          <button mat-flat-button type="submit" [disabled]="busy() || !dirty()">{{ 'qrRotation.save' | transloco }}</button>
        }
      </form>

      @if (displayUrl(); as url) {
        <div class="nx-pila">
          <span class="nx-text-small">{{ 'qrRotation.displayUrl' | transloco }}</span>
          <span class="nx-text-small nx-url" data-testid="display-url">{{ url }}</span>
          <div class="nx-fila-botones">
            <a mat-stroked-button [href]="url" target="_blank" rel="noopener"><mat-icon>open_in_new</mat-icon>{{ 'qrRotation.open' | transloco }}</a>
            <button mat-stroked-button type="button" (click)="copy(url)"><mat-icon>content_copy</mat-icon>{{ 'qrRotation.copy' | transloco }}</button>
            <button mat-stroked-button type="button" [disabled]="busy()" (click)="regenerate()"><mat-icon>autorenew</mat-icon>{{ 'qrRotation.regenerate' | transloco }}</button>
          </div>
          <p class="nx-text-small nx-sec">{{ 'qrRotation.displayHint' | transloco }}</p>
        </div>
      }
    </section>
  `,
})
export class QrRotationCardComponent implements OnInit {
  /** Centro ya creado; nulo en borrador. */
  readonly workSiteId = input<string | null>(null);
  readonly siteLabel = input('');
  /** Borrador (alta de centro): no guarda; el formulario del centro aplica la elección al crearlo. */
  readonly draft = input(false);

  private readonly fb = inject(FormBuilder);
  private readonly geofence = inject(GeofenceService);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);
  private readonly dialog = inject(MatDialog);

  protected readonly options = ROTATION_OPTIONS;
  protected readonly busy = signal(false);
  protected readonly policy = signal<QrPolicy | null>(null);
  private readonly formValue = signal<{ mode: QrMode; rotationSeconds: number }>({ mode: 'STATIC', rotationSeconds: 30 });

  protected readonly form = this.fb.nonNullable.group({
    mode: this.fb.nonNullable.control<QrMode>('STATIC'),
    rotationSeconds: this.fb.nonNullable.control<number>(30),
  });

  /** ¿Lo elegido difiere de lo guardado? */
  protected readonly dirty = computed(() => {
    const p = this.policy();
    const v = this.formValue();
    if (!p) return false;
    if (v.mode !== p.mode) return true;
    return v.mode === 'ROTATING' && v.rotationSeconds !== p.rotationSeconds;
  });

  /** URL de la pantalla: solo con el centro en modo rotativo y una clave emitida. */
  protected readonly displayUrl = computed(() => {
    const p = this.policy();
    if (!p || p.mode !== 'ROTATING' || !p.displayKey) return null;
    return `${window.location.origin}/qr-display/${p.displayKey}`;
  });

  constructor() {
    this.form.valueChanges.subscribe(() => this.formValue.set(this.form.getRawValue()));
  }

  /** Segundos de rotación elegidos en borrador; nulo = QR fijo. */
  pendingRotationSeconds(): number | null {
    const { mode, rotationSeconds } = this.form.getRawValue();
    return mode === 'ROTATING' ? rotationSeconds : null;
  }

  ngOnInit(): void {
    const siteId = this.workSiteId();
    if (this.draft() || !siteId) return;
    this.geofence.qrPolicy(siteId).subscribe({
      next: (p) => this.apply(p),
      error: () => this.notify.error(this.transloco.translate('qrRotation.loadError')),
    });
  }

  protected save(): void {
    const { mode, rotationSeconds } = this.form.getRawValue();
    this.busy.set(true);
    const siteId = this.workSiteId();
    if (!siteId) return;
    this.geofence.updateQrPolicy(siteId, mode === 'ROTATING' ? rotationSeconds : null).subscribe({
      next: (p) => {
        this.apply(p);
        this.busy.set(false);
        this.notify.success(this.transloco.translate(p.mode === 'ROTATING' ? 'qrRotation.enabled' : 'qrRotation.disabled'));
      },
      error: () => {
        this.busy.set(false);
        this.notify.error(this.transloco.translate('qrRotation.saveError'));
      },
    });
  }

  /** La URL anterior deja de funcionar: se confirma. */
  protected regenerate(): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: this.transloco.translate('qrRotation.regenerateTitle', { site: this.siteLabel() }),
          message: this.transloco.translate('qrRotation.regenerateMessage'),
          confirmText: this.transloco.translate('qrRotation.regenerate'),
          color: 'warn',
        },
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) return;
        this.busy.set(true);
        const siteId = this.workSiteId();
        if (!siteId) return;
        this.geofence.regenerateDisplayKey(siteId).subscribe({
          next: (p) => {
            this.apply(p);
            this.busy.set(false);
            this.notify.success(this.transloco.translate('qrRotation.regenerated'));
          },
          error: () => {
            this.busy.set(false);
            this.notify.error(this.transloco.translate('qrRotation.saveError'));
          },
        });
      });
  }

  protected copy(url: string): void {
    void navigator.clipboard?.writeText(url).then(() => this.notify.success(this.transloco.translate('qrRotation.copied')));
  }

  private apply(p: QrPolicy): void {
    this.policy.set(p);
    this.form.setValue({ mode: p.mode, rotationSeconds: p.rotationSeconds ?? 30 });
  }
}
