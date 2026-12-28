import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { AuthStore } from '../../core/auth/auth.store';
import { AlertComponent } from '../../core/ui/alert.component';
import { localizedProblem } from '../../core/ui/problem-detail';
import { ScrollDirective } from '../../core/ui/scroll.directive';
import { NotificationService } from '../../core/ui/notification.service';
import { DirectoryOptionsService, EmployeeOption, employeeLabel } from '../../core/directory/directory-options.service';
import { PayStatus } from './permit.models';
import { PermitService } from './permit.service';

/**
 * Registrar una incapacidad para un colaborador (V40: el personal solo registra incapacidades; los
 * demás permisos los solicita el colaborador desde la app). Drawer sobre el reporte de
 * incapacidades, como las altas del catálogo. Nace aprobada; es una falta (rango de fechas) con
 * motivo INCAPACIDAD. El goce de sueldo solo aparece para quien tiene {@code permit:pay} (RR. HH.);
 * si no se elige, queda pendiente de revisión.
 */
@Component({
  selector: 'app-permit-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule,
    MatFormFieldModule, MatInputModule, MatSelectModule,
    TranslocoPipe,
    AlertComponent,
    ScrollDirective,
  ],
  template: `
    <div class="nx-capa__enc">
      <h2 class="nx-text-heading-3" mat-dialog-title>{{ 'permits.dialog.title' | transloco }}</h2>
      <button mat-icon-button type="button" (click)="close(false)" [attr.aria-label]="'common.close' | transloco"><mat-icon>close</mat-icon></button>
    </div>

    <form [formGroup]="form" class="nx-capa__cuerpo nx-scroll" nxScroll id="permiso" (ngSubmit)="submit()" novalidate aria-live="polite">
      <p class="nx-text-small nx-sec">{{ 'permits.dialog.subtitle' | transloco }}</p>
      @if (problem()) { <app-alert tone="error">{{ problem() }}</app-alert> }
      @if (usersError()) { <app-alert tone="error">{{ 'common.collaboratorsLoadError' | transloco }}</app-alert> }

      <div class="nx-form__grid">
        <mat-form-field appearance="outline" class="nx-campo--ancho">
          <mat-label>{{ 'permits.collaborator' | transloco }}</mat-label>
          <mat-select formControlName="userId" required>
            @for (u of users(); track u.id) {
              <mat-option [value]="u.id">{{ label(u) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'period.from' | transloco }}</mat-label>
          <input matInput type="date" formControlName="startDate" required />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'period.to' | transloco }}</mat-label>
          <input matInput type="date" formControlName="endDate" required />
        </mat-form-field>
        @if (rangeInvalid()) {
          <p class="nx-text-caption err nx-campo--ancho" role="alert">{{ 'projects.rangeInvalid' | transloco }}</p>
        }
        @if (canDecidePay) {
          <mat-form-field appearance="outline" class="nx-campo--ancho">
            <mat-label>{{ 'permits.pay' | transloco }}</mat-label>
            <mat-select formControlName="payStatus">
              <mat-option value="">{{ 'permits.payStatus.PENDING_REVIEW' | transloco }}</mat-option>
              <mat-option value="WITH_PAY">{{ 'permits.payStatus.WITH_PAY' | transloco }}</mat-option>
              <mat-option value="WITHOUT_PAY">{{ 'permits.payStatus.WITHOUT_PAY' | transloco }}</mat-option>
            </mat-select>
          </mat-form-field>
        } @else {
          <p class="nx-text-small nx-sec nx-campo--ancho">{{ 'permits.dialog.payHint' | transloco }}</p>
        }
        <mat-form-field appearance="outline" class="nx-campo--ancho">
          <mat-label>{{ 'permits.notes' | transloco }}</mat-label>
          <textarea matInput rows="2" maxlength="500" formControlName="notes"></textarea>
          <mat-hint>{{ 'users.form.optional' | transloco }}</mat-hint>
        </mat-form-field>
      </div>
    </form>

    <div class="nx-capa__pie">
      <button mat-button type="button" (click)="close(false)"><mat-icon>close</mat-icon>{{ 'common.cancel' | transloco }}</button>
      <button mat-flat-button type="submit" form="permiso" [disabled]="saving()" [attr.aria-busy]="saving()">
        @if (saving()) { <span class="nx-spin" aria-hidden="true"></span> } @else { <mat-icon>save</mat-icon> }
        {{ 'permits.dialog.submit' | transloco }}
      </button>
    </div>
  `,
  styles: [
    `
      h2, p { margin: var(--nx-space-0); }
      mat-form-field { width: 100%; }
      .err { color: var(--nx-color-status-error-fg); }
      .nx-capa__pie .nx-spin { margin-right: var(--nx-space-gap-inline); vertical-align: middle; }
    `,
  ],
})
export class PermitDialogComponent {
  private readonly fb = inject(FormBuilder);
  private readonly service = inject(PermitService);
  private readonly directory = inject(DirectoryOptionsService);
  private readonly notify = inject(NotificationService);
  private readonly dialogRef = inject(MatDialogRef<PermitDialogComponent, boolean>);
  private readonly transloco = inject(TranslocoService);

  private readonly store = inject(AuthStore);
  protected readonly canDecidePay = this.store.hasPermission('permit:pay');

  protected readonly users = signal<EmployeeOption[]>([]);
  protected readonly usersError = signal(false);
  protected readonly label = employeeLabel;
  protected readonly saving = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly form = this.fb.nonNullable.group({
    userId: ['', [Validators.required]],
    startDate: ['', [Validators.required]],
    endDate: ['', [Validators.required]],
    payStatus: ['' as '' | Exclude<PayStatus, 'PENDING_REVIEW'>],
    notes: [''],
  });

  private readonly value = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  /** Fin anterior al inicio. */
  protected readonly rangeInvalid = computed(() => {
    const v = this.value();
    return !!v.startDate && !!v.endDate && v.endDate < v.startDate;
  });

  constructor() {
    // Nadie registra su propia incapacidad (el servidor también lo rechaza).
    const myId = this.store.user()?.userId;
    this.directory.employees().subscribe({
      next: (list) => this.users.set(list.filter((u) => u.id !== myId)),
      error: () => this.usersError.set(true),
    });
  }

  protected close(result: boolean): void {
    this.dialogRef.close(result);
  }

  protected submit(): void {
    // El botón nunca se deshabilita antes del primer intento: los errores aparecen al enviar (C1, C2).
    if (this.form.invalid || this.rangeInvalid()) {
      this.form.markAllAsTouched();
      return;
    }
    this.problem.set(null);
    const raw = this.form.getRawValue();
    this.saving.set(true);
    this.service
      .create({
        userId: raw.userId,
        type: 'ABSENCE',
        reason: 'INCAPACIDAD',
        startDate: raw.startDate,
        endDate: raw.endDate,
        notes: raw.notes.trim() || undefined,
        payStatus: this.canDecidePay && raw.payStatus ? raw.payStatus : undefined,
      })
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.notify.success(this.transloco.translate('permits.dialog.created'));
          this.dialogRef.close(true);
        },
        error: (err: unknown) => {
          this.saving.set(false);
          // 409 (se traslapa con otro permiso) → Aviso en el drawer, sin perder lo escrito.
          const overlap = err instanceof HttpErrorResponse && err.status === 409;
          this.problem.set(
            overlap
              ? this.transloco.translate('permits.dialog.overlap')
              : localizedProblem(this.transloco, err, 'permits.dialog.createError'),
          );
        },
      });
  }
}
