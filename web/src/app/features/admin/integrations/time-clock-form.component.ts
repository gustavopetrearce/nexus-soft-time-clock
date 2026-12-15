import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { WorkSiteOption } from '../../../core/directory/directory-options.service';
import { AlertComponent } from '../../../core/ui/alert.component';
import { LoadingBarComponent } from '../../../core/ui/loading-bar.component';
import { localizedProblem } from '../../../core/ui/problem-detail';
import { TimeClock, TimeClockService } from './time-clock.service';

export interface TimeClockFormData {
  clock?: TimeClock;
  sites: WorkSiteOption[];
}

/** Alta o edición de un reloj (Drawer). Un número de serie repetido se queda abierto con el motivo. */
@Component({
  selector: 'app-time-clock-form',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoPipe,
    AlertComponent,
    LoadingBarComponent,
  ],
  styles: [`h2 { margin: var(--nx-space-0); } mat-form-field { width: 100%; } form { display: flex; flex-direction: column; flex: 1; min-height: var(--nx-space-0); }`],
  template: `
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <div class="nx-capa__enc">
        <h2 class="nx-text-heading-3" mat-dialog-title>{{ (data.clock ? 'timeClocks.edit' : 'timeClocks.new') | transloco }}</h2>
        <button mat-icon-button type="button" [disabled]="saving()" (click)="ref.close()" [attr.aria-label]="'common.close' | transloco"><mat-icon>close</mat-icon></button>
      </div>
      <div class="nx-capa__cuerpo" aria-live="polite">
        <app-loading-bar [active]="saving()" />
        @if (error()) { <app-alert tone="error">{{ error() }}</app-alert> }
        <mat-form-field appearance="outline">
          <mat-label>{{ 'common.name' | transloco }}</mat-label>
          <input matInput formControlName="name" maxlength="120" autocomplete="off" cdkFocusInitial required />
          <mat-hint>{{ 'timeClocks.nameHint' | transloco }}</mat-hint>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'timeClocks.serial' | transloco }}</mat-label>
          <input matInput formControlName="serialNumber" maxlength="64" autocomplete="off" required class="nx-text-code" />
          <mat-hint>{{ 'timeClocks.serialHint' | transloco }}</mat-hint>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'timeClocks.site' | transloco }}</mat-label>
          <mat-select formControlName="workSiteId" required>
            @for (s of data.sites; track s.id) { <mat-option [value]="s.id">{{ s.name }}</mat-option> }
          </mat-select>
          <mat-hint>{{ 'timeClocks.siteHint' | transloco }}</mat-hint>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'timeClocks.allowedIps' | transloco }}</mat-label>
          <input matInput formControlName="allowedIps" autocomplete="off" />
          <mat-hint>{{ 'timeClocks.allowedIpsHint' | transloco }}</mat-hint>
        </mat-form-field>
        <mat-slide-toggle formControlName="active">{{ 'timeClocks.active' | transloco }}</mat-slide-toggle>
      </div>
      <div class="nx-capa__pie">
        <button mat-button type="button" [disabled]="saving()" (click)="ref.close()"><mat-icon>close</mat-icon>{{ 'common.cancel' | transloco }}</button>
        <button mat-flat-button type="submit" [disabled]="saving()" [attr.aria-busy]="saving()"><mat-icon>save</mat-icon>{{ 'common.save' | transloco }}</button>
      </div>
    </form>
  `,
})
export class TimeClockFormComponent {
  private readonly service = inject(TimeClockService);
  private readonly transloco = inject(TranslocoService);
  protected readonly data = inject<TimeClockFormData>(MAT_DIALOG_DATA);
  protected readonly ref = inject(MatDialogRef<TimeClockFormComponent, boolean>);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: [this.data.clock?.name ?? '', Validators.required],
    serialNumber: [this.data.clock?.serialNumber ?? '', Validators.required],
    workSiteId: [this.data.clock?.workSiteId ?? '', Validators.required],
    allowedIps: [(this.data.clock?.allowedIps ?? []).join(', ')],
    active: [this.data.clock?.active ?? true],
  });
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected save(): void {
    if (this.saving()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const request = {
      name: v.name.trim(),
      serialNumber: v.serialNumber.trim(),
      workSiteId: v.workSiteId,
      allowedIps: v.allowedIps.split(/[\s,;]+/).filter(Boolean),
      active: v.active,
    };
    this.saving.set(true);
    this.error.set(null);
    const call = this.data.clock ? this.service.update(this.data.clock.id, request) : this.service.create(request);
    call.subscribe({
      next: () => this.ref.close(true),
      error: (err) => {
        this.error.set(localizedProblem(this.transloco, err, 'timeClocks.saveError'));
        this.saving.set(false);
      },
    });
  }
}
