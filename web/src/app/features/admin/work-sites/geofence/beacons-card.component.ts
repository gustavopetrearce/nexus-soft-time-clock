import { Component, OnInit, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleChange, MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ConfirmDialogComponent } from '../../../../core/ui/confirm-dialog.component';
import { NotificationService } from '../../../../core/ui/notification.service';
import { localizedProblem } from '../../../../core/ui/problem-detail';
import { BeaconSettings, SiteBeacon } from './geofence.models';
import { GeofenceService } from './geofence.service';

/** 20 y 12 dígitos hexadecimales; se admiten espacios, guiones, dos puntos y prefijo 0x. */
const NAMESPACE = /^(0x)?[0-9a-fA-F\s:-]{20,40}$/;
const INSTANCE = /^(0x)?[0-9a-fA-F\s:-]{12,30}$/;

/**
 * Beacons Bluetooth del centro (V42). Opcional: por defecto el centro no los exige. Se dan de alta
 * con el namespace y la instancia Eddystone-UID que muestra la app del fabricante del beacon y,
 * con al menos uno, se puede exigir que el celular lo detecte al registrar.
 */
@Component({
  selector: 'app-beacons-card',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSlideToggleModule,
    TranslocoPipe,
  ],
  styles: [
    `
      h2, p { margin: var(--nx-space-0); }
      form { display: flex; flex-direction: column; align-items: flex-start; gap: var(--nx-space-gap-related); }
      mat-form-field { width: 100%; }
      ul { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--nx-space-gap-related); }
      li { display: flex; align-items: center; justify-content: space-between; gap: var(--nx-space-gap-inline); }
      .nx-id { word-break: break-all; font-family: var(--nx-font-family-mono, monospace); }
      .cab { all: unset; box-sizing: border-box; width: 100%; display: flex; align-items: center; gap: var(--nx-space-gap-inline); cursor: pointer; border-radius: var(--nx-radius-sm); }
      .cab:focus-visible { outline: 2px solid var(--nx-color-border-focus, var(--nx-color-action-primary)); outline-offset: 4px; }
      .cab h2 { flex: 1; }
      .cab mat-icon { transition: transform 150ms ease; }
      .cab[aria-expanded='true'] mat-icon { transform: rotate(180deg); }
      .cuerpo { display: flex; flex-direction: column; gap: var(--nx-space-gap-related); margin-top: var(--nx-space-3); }
    `,
  ],
  template: `
    <section class="nx-panel" [attr.aria-label]="'beacons.title' | transloco">
      <button type="button" class="cab" [attr.aria-expanded]="open()" aria-controls="beacons-cuerpo"
              (click)="open.set(!open())" data-testid="beacons-toggle">
        <h2 class="nx-text-heading-4">{{ 'beacons.title' | transloco }}</h2>
        @if (settings(); as s) {
          <span class="nx-text-small nx-sec" data-testid="beacons-summary">{{ summary(s) }}</span>
        }
        <mat-icon aria-hidden="true">expand_more</mat-icon>
      </button>

      @if (open()) {
      <div class="cuerpo" id="beacons-cuerpo">
      <p class="nx-text-small nx-sec">{{ 'beacons.text' | transloco }}</p>

      @if (settings(); as s) {
        <mat-slide-toggle [checked]="s.required" [disabled]="busy() || (!s.required && s.beacons.length === 0)"
                          (change)="toggleRequired($event)" data-testid="beacon-required">
          {{ 'beacons.require' | transloco }}
        </mat-slide-toggle>
        @if (!s.required && s.beacons.length === 0) {
          <p class="nx-text-small nx-sec">{{ 'beacons.requireHint' | transloco }}</p>
        }

        @if (s.beacons.length) {
          <ul>
            @for (b of s.beacons; track b.id) {
              <li data-testid="beacon-row">
                <span class="nx-text-small">
                  <strong>{{ b.label || ('beacons.noLabel' | transloco) }}</strong><br />
                  <span class="nx-id">{{ b.namespaceId }} · {{ b.instanceId }}</span>
                </span>
                <button mat-icon-button type="button" [disabled]="busy()" (click)="remove(b)"
                        [attr.aria-label]="'beacons.remove' | transloco">
                  <mat-icon>delete</mat-icon>
                </button>
              </li>
            }
          </ul>
        }

        <form [formGroup]="form" (ngSubmit)="add()" novalidate>
          <mat-form-field appearance="outline">
            <mat-label>{{ 'beacons.namespace' | transloco }}</mat-label>
            <input matInput formControlName="namespaceId" autocomplete="off" />
            <mat-hint>{{ 'beacons.namespaceHint' | transloco }}</mat-hint>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>{{ 'beacons.instance' | transloco }}</mat-label>
            <input matInput formControlName="instanceId" autocomplete="off" />
            <mat-hint>{{ 'beacons.instanceHint' | transloco }}</mat-hint>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>{{ 'beacons.label' | transloco }}</mat-label>
            <input matInput formControlName="label" maxlength="100" />
          </mat-form-field>
          <button mat-stroked-button type="submit" [disabled]="busy() || form.invalid">
            <mat-icon>add</mat-icon>{{ 'beacons.add' | transloco }}
          </button>
        </form>
      }
      </div>
      }
    </section>
  `,
})
export class BeaconsCardComponent implements OnInit {
  /** Centro ya creado; nulo en borrador. */
  readonly workSiteId = input<string | null>(null);
  readonly siteLabel = input('');
  /** Borrador (alta de centro): los beacons quedan en memoria y el formulario los da de alta al crear. */
  readonly draft = input(false);

  private readonly fb = inject(FormBuilder);
  private readonly geofence = inject(GeofenceService);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);
  private readonly dialog = inject(MatDialog);

  protected readonly busy = signal(false);
  /** Cerrada por defecto: es opcional y ocupa mucho espacio; el encabezado muestra el resumen. */
  protected readonly open = signal(false);
  protected readonly settings = signal<BeaconSettings | null>(null);

  protected readonly form = this.fb.nonNullable.group({
    namespaceId: this.fb.nonNullable.control('', [Validators.required, Validators.pattern(NAMESPACE)]),
    instanceId: this.fb.nonNullable.control('', [Validators.required, Validators.pattern(INSTANCE)]),
    label: this.fb.nonNullable.control(''),
  });

  /** «Exigido · 2 beacons» / «No exigido · sin beacons». */
  protected summary(s: BeaconSettings): string {
    const t = (k: string, p?: Record<string, unknown>) => this.transloco.translate(k, p);
    const count = s.beacons.length === 0 ? t('beacons.summaryNone')
      : s.beacons.length === 1 ? t('beacons.summaryOne') : t('beacons.summaryMany', { count: s.beacons.length });
    return t(s.required ? 'beacons.summaryRequired' : 'beacons.summaryOptional') + ' · ' + count;
  }

  ngOnInit(): void {
    this.reload();
  }

  /** Beacons capturados en borrador. */
  pendingBeacons(): { namespaceId: string; instanceId: string; label?: string }[] {
    return (this.settings()?.beacons ?? []).map((b) => ({ namespaceId: b.namespaceId, instanceId: b.instanceId, label: b.label || undefined }));
  }

  pendingRequired(): boolean {
    return !!this.settings()?.required;
  }

  protected toggleRequired(event: MatSlideToggleChange): void {
    const siteId = this.workSiteId();
    if (this.draft() || !siteId) {
      this.settings.update((s) => (s ? { ...s, required: event.checked } : s));
      return;
    }
    this.busy.set(true);
    this.geofence.setBeaconsRequired(siteId, event.checked).subscribe({
      next: (s) => {
        this.settings.set(s);
        this.busy.set(false);
        this.notify.success(this.transloco.translate(s.required ? 'beacons.requiredOn' : 'beacons.requiredOff'));
      },
      error: (e) => {
        event.source.checked = !event.checked;
        this.busy.set(false);
        this.notify.error(localizedProblem(this.transloco, e, 'beacons.saveError'));
      },
    });
  }

  protected add(): void {
    if (this.form.invalid) return;
    const { namespaceId, instanceId, label } = this.form.getRawValue();
    const siteId = this.workSiteId();
    if (this.draft() || !siteId) {
      const beacon: SiteBeacon = { id: crypto.randomUUID(), namespaceId, instanceId, label: label || null };
      this.settings.update((s) => (s ? { ...s, beacons: [...s.beacons, beacon] } : s));
      this.form.reset();
      return;
    }
    this.busy.set(true);
    this.geofence.addBeacon(siteId, { namespaceId, instanceId, label: label || undefined }).subscribe({
      next: () => {
        this.form.reset();
        this.notify.success(this.transloco.translate('beacons.added'));
        this.reload();
      },
      error: (e) => {
        this.busy.set(false);
        this.notify.error(localizedProblem(this.transloco, e, 'beacons.saveError'));
      },
    });
  }

  protected remove(beacon: SiteBeacon): void {
    const siteId = this.workSiteId();
    if (this.draft() || !siteId) {
      this.settings.update((s) => {
        if (!s) return s;
        const beacons = s.beacons.filter((b) => b.id !== beacon.id);
        return { ...s, beacons, required: beacons.length ? s.required : false };
      });
      return;
    }
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: this.transloco.translate('beacons.removeTitle', { site: this.siteLabel() }),
          message: this.transloco.translate('beacons.removeMessage', { label: beacon.label || beacon.instanceId }),
          confirmText: this.transloco.translate('beacons.remove'),
          color: 'warn',
        },
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) return;
        this.busy.set(true);
        this.geofence.removeBeacon(siteId, beacon.id).subscribe({
          next: () => {
            this.notify.success(this.transloco.translate('beacons.removed'));
            this.reload();
          },
          error: (e) => {
            this.busy.set(false);
            this.notify.error(localizedProblem(this.transloco, e, 'beacons.saveError'));
          },
        });
      });
  }

  private reload(): void {
    const siteId = this.workSiteId();
    if (this.draft() || !siteId) {
      this.settings.set({ workSiteId: '', required: false, beacons: [] });
      this.busy.set(false);
      return;
    }
    this.geofence.beacons(siteId).subscribe({
      next: (s) => {
        this.settings.set(s);
        this.busy.set(false);
      },
      error: () => {
        this.busy.set(false);
        this.notify.error(this.transloco.translate('beacons.loadError'));
      },
    });
  }
}
