import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { forkJoin, of, switchMap } from 'rxjs';

import { DirectoryOptionsService, EmployeeOption, employeeLabel } from '../../../core/directory/directory-options.service';
import { AlertComponent } from '../../../core/ui/alert.component';
import { EmptyStateComponent } from '../../../core/ui/empty-state.component';
import { LoadingBarComponent } from '../../../core/ui/loading-bar.component';
import { NotificationService } from '../../../core/ui/notification.service';
import { localizedProblem } from '../../../core/ui/problem-detail';
import { ScrollDirective } from '../../../core/ui/scroll.directive';
import { DepartmentPerson } from './department.models';
import { DepartmentService } from './department.service';

export interface DepartmentDrawerData {
  /** Departamento a editar; sin él, se crea uno nuevo. */
  departmentId: string | null;
}

/**
 * Nuevo o editar departamento (drawer sobre el catálogo): nombre, supervisor (solo quien aprueba
 * vacaciones o permisos) y personal. El supervisor no puede estar en su propio personal.
 */
@Component({
  selector: 'app-department-form',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoPipe,
    AlertComponent,
    EmptyStateComponent,
    LoadingBarComponent,
    ScrollDirective,
  ],
  styles: [
    `
      h2 { margin: var(--nx-space-0); }
      mat-form-field { width: 100%; }
      form { display: flex; flex-direction: column; gap: var(--nx-space-gap-related); }
      .nx-capa__pie .nx-spin { margin-right: var(--nx-space-gap-inline); vertical-align: middle; }
    `,
  ],
  template: `
    <div class="nx-capa__enc">
      <h2 class="nx-text-heading-3" mat-dialog-title>{{ (isEdit ? 'departments.edit' : 'departments.new') | transloco }}</h2>
      <button mat-icon-button type="button" mat-dialog-close [attr.aria-label]="'common.close' | transloco"><mat-icon>close</mat-icon></button>
    </div>

    <div class="nx-capa__cuerpo nx-scroll" nxScroll aria-live="polite">
      <app-loading-bar [active]="loading()" />
      @if (error()) {
        <app-empty-state tone="error" [message]="'common.loadError' | transloco" [description]="'common.loadErrorHint' | transloco" />
      } @else {
        <form id="departamento" [formGroup]="form" (ngSubmit)="save()" novalidate>
          @if (problem()) { <app-alert tone="error">{{ problem() }}</app-alert> }

          <mat-form-field appearance="outline">
            <mat-label>{{ 'common.name' | transloco }}</mat-label>
            <input matInput formControlName="name" required maxlength="120" autocomplete="off" />
          </mat-form-field>

          <mat-form-field appearance="outline">
            <mat-label>{{ 'departments.supervisor' | transloco }}</mat-label>
            <mat-select formControlName="supervisorId" required>
              @for (s of supervisors(); track s.id) {
                <mat-option [value]="s.id">{{ personLabel(s) }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ 'departments.supervisorHint' | transloco }}</mat-hint>
          </mat-form-field>

          <mat-form-field appearance="outline">
            <mat-label>{{ 'departments.members' | transloco }}</mat-label>
            <mat-select formControlName="memberIds" multiple>
              @for (e of memberOptions(); track e.id) {
                <mat-option [value]="e.id">{{ label(e) }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ 'departments.membersHint' | transloco }}</mat-hint>
          </mat-form-field>
        </form>
      }
    </div>

    <div class="nx-capa__pie">
      <button mat-button type="button" mat-dialog-close><mat-icon>close</mat-icon>{{ 'common.cancel' | transloco }}</button>
      <button mat-flat-button type="submit" form="departamento" [disabled]="saving() || loading()" [attr.aria-busy]="saving()">
        @if (saving()) { <span class="nx-spin" aria-hidden="true"></span> } @else { <mat-icon>save</mat-icon> }
        {{ 'common.save' | transloco }}
      </button>
    </div>
  `,
})
export class DepartmentFormComponent {
  private readonly fb = inject(FormBuilder);
  private readonly data = inject<DepartmentDrawerData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<DepartmentFormComponent, boolean>>(MatDialogRef);
  private readonly service = inject(DepartmentService);
  private readonly directory = inject(DirectoryOptionsService);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);

  protected readonly isEdit = !!this.data.departmentId;
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly supervisors = signal<DepartmentPerson[]>([]);
  private readonly employees = signal<EmployeeOption[]>([]);
  private readonly supervisorId = signal<string>('');
  /** El supervisor elegido no aparece entre el personal: no puede supervisarse a sí mismo. */
  protected readonly memberOptions = computed(() => this.employees().filter((e) => e.id !== this.supervisorId()));

  protected readonly form = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(120)]],
    supervisorId: ['', [Validators.required]],
    memberIds: [[] as string[]],
  });

  protected readonly label = employeeLabel;

  constructor() {
    this.form.controls.supervisorId.valueChanges.subscribe((id) => {
      this.supervisorId.set(id);
      const members = this.form.controls.memberIds.value;
      if (members.includes(id)) this.form.controls.memberIds.setValue(members.filter((m) => m !== id));
    });
    const id = this.data.departmentId;
    forkJoin({
      supervisors: this.service.supervisorOptions(),
      employees: this.directory.employees(),
      department: id ? this.service.get(id) : of(null),
      members: id ? this.service.members(id) : of([] as DepartmentPerson[]),
    }).subscribe({
      next: ({ supervisors, employees, department, members }) => {
        this.supervisors.set(supervisors);
        this.employees.set(employees);
        if (department) {
          this.form.reset({
            name: department.name,
            supervisorId: department.supervisorId,
            memberIds: members.map((m) => m.id),
          });
        }
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  protected personLabel(p: DepartmentPerson): string {
    return p.employeeCode ? `${p.fullName} · ${p.employeeCode}` : p.fullName;
  }

  protected save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { name, supervisorId, memberIds } = this.form.getRawValue();
    const request = { name: name.trim(), supervisorId };
    this.saving.set(true);
    this.problem.set(null);
    const id = this.data.departmentId;
    const saved$ = id ? this.service.update(id, request) : this.service.create(request);
    saved$.pipe(switchMap((d) => this.service.replaceMembers(d.id, memberIds))).subscribe({
      next: () => {
        this.notify.success(this.transloco.translate(id ? 'departments.updated' : 'departments.created'));
        this.ref.close(true);
      },
      error: (err) => {
        this.saving.set(false);
        this.problem.set(localizedProblem(this.transloco, err, 'departments.saveError'));
      },
    });
  }
}
