import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, FormGroupDirective, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelect, MatSelectModule } from '@angular/material/select';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { catchError, forkJoin, map, of, switchMap } from 'rxjs';

import { AppDatePipe } from '../../../core/i18n/app-date.pipe';
import { AlertComponent } from '../../../core/ui/alert.component';
import { debouncedSearch } from '../../../core/ui/catalog';
import { ConfirmDialogComponent } from '../../../core/ui/confirm-dialog.component';
import { EmptyStateComponent } from '../../../core/ui/empty-state.component';
import { LoadingBarComponent } from '../../../core/ui/loading-bar.component';
import { NotificationService } from '../../../core/ui/notification.service';
import { localizedProblem } from '../../../core/ui/problem-detail';
import { ScrollDirective } from '../../../core/ui/scroll.directive';
import { DepartmentOption, DirectoryOptionsService, EmployeeOption, WorkSiteOption, employeeLabel } from '../../../core/directory/directory-options.service';
import { Assignment, AssignmentUpdate, Schedule, Shift, WEEKDAYS, Weekday } from './scheduling.models';
import { SchedulingService } from './scheduling.service';

export interface AssignShiftData {
  schedules: Schedule[];
}

/** Turno con el nombre de su horario, para el selector y la lista de asignaciones. */
interface ShiftOption extends Shift {
  scheduleName: string;
}

/**
 * P30 · Asignar turno (drawer): colaborador (buscado en el servidor), turno de cualquier horario,
 * centro opcional y vigencia; el fin es opcional y no puede ser anterior al inicio. Debajo se ven
 * las asignaciones del colaborador elegido, que se pueden editar (en este mismo formulario) o eliminar.
 */
@Component({
  selector: 'app-assign-shift-drawer',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoPipe,
    AppDatePipe,
    AlertComponent,
    EmptyStateComponent,
    LoadingBarComponent,
    ScrollDirective,
  ],
  styles: [
    `
      h2, h3, ul { margin: var(--nx-space-0); }
      mat-form-field { width: 100%; }
      .nx-capa__pie .nx-spin { margin-right: var(--nx-space-gap-inline); vertical-align: middle; }
    `,
  ],
  template: `
    <div class="nx-capa__enc">
      <h2 class="nx-text-heading-3" mat-dialog-title>{{ (editing() ? 'scheduling.editAssignment' : 'scheduling.assignShift') | transloco }}</h2>
      <button mat-icon-button type="button" mat-dialog-close [attr.aria-label]="'common.close' | transloco"><mat-icon>close</mat-icon></button>
    </div>

    <form class="nx-capa__cuerpo nx-scroll" nxScroll id="asignar-turno" [formGroup]="form" (ngSubmit)="save()" novalidate aria-live="polite">
      <app-loading-bar [active]="loading()" />
      @if (rangeInvalid()) { <app-alert #rangeAlert tone="error">{{ 'scheduling.rangeInvalid' | transloco }}</app-alert> }
      @if (problem()) { <app-alert #problemAlert tone="error">{{ problem() }}</app-alert> }

      @if (editing(); as a) {
        <app-alert>{{ 'scheduling.editingAssignment' | transloco: { name: assignmentLabel(a) } }}</app-alert>
      } @else {
        <mat-form-field appearance="outline">
          <mat-label>{{ 'scheduling.searchCollaborator' | transloco }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput type="search" [formControl]="userSearch" autocomplete="off" />
        </mat-form-field>
      }
      <mat-form-field appearance="outline">
        <mat-label>{{ 'scheduling.collaborators' | transloco }}</mat-label>
        <mat-select formControlName="userIds" multiple required>
          @for (u of userOptions(); track u.id) {
            <mat-option [value]="u.id">{{ label(u) }}</mat-option>
          }
        </mat-select>
        <mat-hint>{{ 'scheduling.selectedCount' | transloco: { n: selectedCount() } }}</mat-hint>
      </mat-form-field>
      @if (!editing() && departments().length > 0) {
        <div class="nx-form__grid">
          <mat-form-field appearance="outline">
            <mat-label>{{ 'scheduling.addDepartment' | transloco }}</mat-label>
            <mat-select (selectionChange)="addDepartment($event.value); $event.source.writeValue(null)">
              @for (d of departments(); track d.id) { <mat-option [value]="d.id">{{ d.name }}</mat-option> }
            </mat-select>
            <mat-hint>{{ 'scheduling.addDepartmentHint' | transloco }}</mat-hint>
          </mat-form-field>
          @if (selectedCount() > 0) {
            <button mat-button type="button" (click)="clearUsers()">{{ 'scheduling.clearCollaborators' | transloco }}</button>
          }
        </div>
      }
      <mat-form-field appearance="outline">
        <mat-label>{{ 'scheduling.shift' | transloco }}</mat-label>
        <mat-select #shiftSelect formControlName="shiftId" required>
          @for (s of shiftOptions(); track s.id) {
            <mat-option [value]="s.id">{{ s.scheduleName }} · {{ s.name }} {{ s.startTime.substring(0, 5) }}–{{ s.endTime.substring(0, 5) }}</mat-option>
          }
        </mat-select>
      </mat-form-field>
      <mat-form-field appearance="outline">
        <mat-label>{{ 'scheduling.siteOptional' | transloco }}</mat-label>
        <mat-select formControlName="workSiteId">
          <mat-option [value]="''">—</mat-option>
          @for (w of workSites(); track w.id) { <mat-option [value]="w.id">{{ w.name }}</mat-option> }
        </mat-select>
      </mat-form-field>
      <div class="nx-form__grid">
        <mat-form-field appearance="outline">
          <mat-label>{{ 'period.from' | transloco }}</mat-label>
          <input matInput type="date" formControlName="validFrom" required />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'scheduling.toOptional' | transloco }}</mat-label>
          <input matInput type="date" formControlName="validTo" />
        </mat-form-field>
      </div>

      <div class="nx-opciones">
        <span class="nx-campo__label" id="dias-label">{{ 'scheduling.weekdays.label' | transloco }}</span>
        <mat-button-toggle-group multiple formControlName="weekdays" aria-labelledby="dias-label" hideMultipleSelectionIndicator>
          @for (d of weekdayOptions; track d) {
            <mat-button-toggle [value]="d" [attr.aria-label]="'scheduling.weekdays.long.' + d | transloco">{{ 'scheduling.weekdays.short.' + d | transloco }}</mat-button-toggle>
          }
        </mat-button-toggle-group>
        <p class="nx-text-small nx-sec">{{ 'scheduling.weekdays.hint' | transloco }}</p>
      </div>
      <mat-form-field appearance="outline">
        <mat-label>{{ 'scheduling.everyWeeks.label' | transloco }}</mat-label>
        <input matInput type="number" min="1" max="8" formControlName="everyWeeks" />
        <mat-hint>{{ 'scheduling.everyWeeks.hint' | transloco }}</mat-hint>
      </mat-form-field>

      <h3 #listTitle class="nx-text-heading-4" tabindex="-1">{{ 'scheduling.assignments' | transloco }}</h3>
      @if (selectedCount() === 0) {
        <app-empty-state icon="person" [message]="'scheduling.pickUser' | transloco" />
      } @else if (selectedCount() > 1) {
        <p class="nx-text-small nx-sec">{{ 'scheduling.assignmentsOfOne' | transloco }}</p>
      } @else if (assignments().length === 0) {
        <p class="nx-text-small nx-sec">{{ 'scheduling.noAssignments' | transloco }}</p>
      } @else {
        <ul class="nx-lista">
          @for (a of assignments(); track a.id) {
            <li class="nx-lista__fila">
              <div class="nx-lista__texto">
                <span>{{ shiftLabel(a.shiftId) }}</span>
                <span class="nx-lista__secundario">
                  {{ siteLabel(a.workSiteId) }} ·
                  <span class="nx-text-numeric">{{ a.validFrom | appDate: 'dd/MM/yyyy' }} → {{ a.validTo ? (a.validTo | appDate: 'dd/MM/yyyy') : '—' }}</span>
                  · {{ daysLabel(a) }}
                </span>
              </div>
              <div class="nx-lista__trail">
                <button mat-icon-button type="button" [disabled]="saving()" (click)="edit(a)"
                        [attr.aria-label]="'scheduling.editAssignmentOf' | transloco: { name: assignmentLabel(a) }"><mat-icon>edit</mat-icon></button>
                <button mat-icon-button type="button" [disabled]="saving()" (click)="remove(a)"
                        [attr.aria-label]="'scheduling.deleteAssignmentOf' | transloco: { name: assignmentLabel(a) }"><mat-icon>delete</mat-icon></button>
              </div>
            </li>
          }
        </ul>
      }
    </form>

    <div class="nx-capa__pie">
      @if (editing()) {
        <button mat-button type="button" [disabled]="saving()" (click)="cancelEdit()"><mat-icon>close</mat-icon>{{ 'scheduling.cancelEdit' | transloco }}</button>
      } @else {
        <button mat-button type="button" mat-dialog-close><mat-icon>close</mat-icon>{{ 'common.cancel' | transloco }}</button>
      }
      <button mat-flat-button type="submit" form="asignar-turno" [disabled]="saving()" [attr.aria-busy]="saving()">
        @if (saving()) { <span class="nx-spin" aria-hidden="true"></span> } @else { <mat-icon>save</mat-icon> }
        {{ (editing() ? 'common.saveChanges' : 'common.save') | transloco }}
      </button>
    </div>
  `,
})
export class AssignShiftDrawerComponent {
  private readonly data = inject<AssignShiftData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<AssignShiftDrawerComponent, boolean>>(MatDialogRef);
  private readonly service = inject(SchedulingService);
  private readonly directory = inject(DirectoryOptionsService);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);
  private readonly fb = inject(FormBuilder);
  private readonly dialog = inject(MatDialog);

  private readonly formDir = viewChild.required(FormGroupDirective);
  private readonly shiftSelect = viewChild.required<MatSelect>('shiftSelect');
  private readonly listTitle = viewChild.required<ElementRef<HTMLElement>>('listTitle');
  private readonly rangeAlert = viewChild<unknown, ElementRef<HTMLElement>>('rangeAlert', { read: ElementRef });
  private readonly problemAlert = viewChild<unknown, ElementRef<HTMLElement>>('problemAlert', { read: ElementRef });

  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly problem = signal<string | null>(null);
  protected readonly users = signal<EmployeeOption[]>([]);
  protected readonly departments = signal<DepartmentOption[]>([]);
  /** Los elegidos, para que sigan en la lista aunque la búsqueda ya no los traiga. */
  private readonly picked = signal(new Map<string, EmployeeOption>());
  protected readonly userOptions = computed(() => {
    const found = this.users();
    const ids = new Set(found.map((u) => u.id));
    return [...[...this.picked().values()].filter((u) => !ids.has(u.id)), ...found];
  });
  protected readonly workSites = signal<WorkSiteOption[]>([]);
  protected readonly label = employeeLabel;
  protected readonly shiftOptions = signal<ShiftOption[]>([]);
  protected readonly assignments = signal<Assignment[]>([]);
  /** La asignación que se está editando en el formulario; nula = se asigna una nueva. */
  protected readonly editing = signal<Assignment | null>(null);

  protected readonly userSearch = this.fb.nonNullable.control('');
  protected readonly form = this.fb.nonNullable.group({
    userIds: [[] as string[], Validators.required],
    shiftId: ['', Validators.required],
    workSiteId: [''],
    validFrom: ['', Validators.required],
    validTo: [''],
    weekdays: [[] as Weekday[]],
    everyWeeks: [1, [Validators.required, Validators.min(1), Validators.max(8)]],
  });

  protected readonly weekdayOptions = WEEKDAYS;

  /** "Lun, Mié · cada 2 semanas"; sin días, "Todos los días". */
  protected daysLabel(a: Assignment): string {
    const days = a.weekdays?.length
      ? WEEKDAYS.filter((d) => a.weekdays!.includes(d))
          .map((d) => this.transloco.translate('scheduling.weekdays.short.' + d))
          .join(', ')
      : this.transloco.translate('scheduling.weekdays.all');
    const every = a.everyWeeks && a.everyWeeks > 1 ? ' · ' + this.transloco.translate('scheduling.everyWeeks.summary', { n: a.everyWeeks }) : '';
    return days + every;
  }

  // getRawValue: al editar, el colaborador está deshabilitado y `valueChanges` lo omitiría.
  private readonly value = toSignal(this.form.valueChanges.pipe(map(() => this.form.getRawValue())), {
    initialValue: this.form.getRawValue(),
  });
  protected readonly selectedCount = computed(() => this.value().userIds.length);
  /** Lo capturado antes de editar: el segundo turno que chocó se retoma al terminar. */
  private draft = this.form.getRawValue();

  /** Suma a la selección a todo el personal del departamento. */
  protected addDepartment(departmentId: string | null): void {
    if (!departmentId) return;
    this.directory.employees(undefined, 500, departmentId).subscribe({
      next: (staff) => {
        const map = new Map(this.picked());
        staff.forEach((u) => map.set(u.id, u));
        this.picked.set(map);
        this.form.controls.userIds.setValue([...new Set([...this.form.controls.userIds.value, ...staff.map((u) => u.id)])]);
      },
      error: () => this.notify.error(this.transloco.translate('common.loadError')),
    });
  }

  protected clearUsers(): void {
    this.form.controls.userIds.setValue([]);
  }
  /** Fin vacío o igual o posterior al inicio (HIFI/08 R4). */
  protected readonly rangeInvalid = computed(() => {
    const { validFrom, validTo } = this.value();
    return !!validFrom && !!validTo && validTo < validFrom;
  });

  constructor() {
    // El aviso va arriba del formulario: con el cuerpo desplazado hasta los días no se vería.
    effect(() => this.problemAlert()?.nativeElement.scrollIntoView({ block: 'nearest' }));
    debouncedSearch(this.userSearch.valueChanges)
      .pipe(
        switchMap((term) => this.directory.employees(term, 50).pipe(catchError(() => of(null)))),
        takeUntilDestroyed(),
      )
      .subscribe((list) => list && this.users.set(list));
    this.form.controls.userIds.valueChanges.pipe(takeUntilDestroyed()).subscribe((ids) => {
      const byId = new Map(this.userOptions().map((u) => [u.id, u]));
      this.picked.set(new Map(ids.filter((id) => byId.has(id)).map((id) => [id, byId.get(id)!])));
      this.loadAssignments(ids.length === 1 ? ids[0] : '');
    });
    this.directory.departments().subscribe({ next: (list) => this.departments.set(list), error: () => this.departments.set([]) });

    forkJoin({
      users: this.directory.employees(undefined, 50),
      sites: this.directory.workSites(),
      // forkJoin de una lista vacía no emite: sin horarios no hay turnos que pedir.
      shifts: this.data.schedules.length
        ? forkJoin(
            this.data.schedules.map((s) =>
              this.service.listShifts(s.id).pipe(
                map((list) => list.map((shift) => ({ ...shift, scheduleName: s.name }))),
                catchError(() => of([] as ShiftOption[])),
              ),
            ),
          ).pipe(map((lists) => lists.flat()))
        : of([] as ShiftOption[]),
    }).subscribe({
      next: ({ users, sites, shifts }) => {
        this.users.set(users);
        this.workSites.set(sites);
        this.shiftOptions.set(shifts);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.problem.set(localizedProblem(this.transloco, err, 'common.loadError'));
      },
    });
  }

  private loadAssignments(userId: string): void {
    this.assignments.set([]);
    if (!userId) return;
    this.service.listAssignments(userId).subscribe({
      next: (list) => this.assignments.set(list),
      error: () => this.notify.error(this.transloco.translate('scheduling.assignmentsError')),
    });
  }

  protected shiftLabel(shiftId: string): string {
    const s = this.shiftOptions().find((o) => o.id === shiftId);
    return s ? `${s.scheduleName} · ${s.name} (${s.startTime.substring(0, 5)}–${s.endTime.substring(0, 5)})` : shiftId;
  }

  protected siteLabel(workSiteId?: string): string {
    return (workSiteId && this.workSites().find((w) => w.id === workSiteId)?.name) || '—';
  }

  protected assignmentLabel(a: Assignment): string {
    return `${this.shiftLabel(a.shiftId)} · ${this.daysLabel(a)}`;
  }

  protected edit(a: Assignment): void {
    if (!this.editing()) this.draft = this.form.getRawValue();
    this.editing.set(a);
    this.problem.set(null);
    this.form.controls.userIds.disable({ emitEvent: false });
    this.form.patchValue({
      shiftId: a.shiftId,
      workSiteId: a.workSiteId ?? '',
      validFrom: a.validFrom,
      validTo: a.validTo ?? '',
      weekdays: [...(a.weekdays ?? [])],
      everyWeeks: a.everyWeeks ?? 1,
    });
    this.shiftSelect().focus();
  }

  protected cancelEdit(): void {
    this.endEdit();
    this.shiftSelect().focus();
  }

  /** Vuelve al alta con lo que había capturado; al reponer el colaborador se recarga su lista. */
  private endEdit(): void {
    this.editing.set(null);
    this.problem.set(null);
    this.form.controls.userIds.enable({ emitEvent: false });
    this.formDir().resetForm(this.draft);
  }

  protected remove(a: Assignment): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: this.transloco.translate('scheduling.deleteAssignmentTitle'),
          message: this.transloco.translate('scheduling.deleteAssignmentMessage', { name: this.assignmentLabel(a) }),
          confirmText: this.transloco.translate('scheduling.deleteAssignmentConfirm'),
          color: 'warn',
        },
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) return;
        this.saving.set(true);
        this.problem.set(null);
        this.service.deleteAssignment(a.id).subscribe({
          next: () => {
            this.saving.set(false);
            this.notify.success(this.transloco.translate('scheduling.assignmentDeleted'));
            if (this.editing()?.id === a.id) {
              this.endEdit();
            } else {
              const ids = this.form.getRawValue().userIds;
              this.loadAssignments(ids.length === 1 ? ids[0] : '');
            }
            this.listTitle().nativeElement.focus();
          },
          error: (err) => {
            this.saving.set(false);
            this.notify.error(localizedProblem(this.transloco, err, 'scheduling.assignmentDeleteError'));
          },
        });
      });
  }

  protected save(): void {
    if (this.form.invalid || this.rangeInvalid()) {
      this.form.markAllAsTouched();
      // Solo al guardar: mientras se escriben las fechas no se mueve la vista.
      this.rangeAlert()?.nativeElement.scrollIntoView({ block: 'nearest' });
      return;
    }
    const raw = this.form.getRawValue();
    this.saving.set(true);
    this.problem.set(null);
    const request: AssignmentUpdate = {
      shiftId: raw.shiftId,
      workSiteId: raw.workSiteId || undefined,
      validFrom: raw.validFrom,
      validTo: raw.validTo || undefined,
      weekdays: raw.weekdays,
      everyWeeks: raw.everyWeeks,
    };
    const editing = this.editing();
    if (editing) {
      this.service.updateAssignment(editing.id, request).subscribe({
        next: () => {
          this.saving.set(false);
          this.notify.success(this.transloco.translate('scheduling.assignmentUpdated'));
          this.cancelEdit();
        },
        error: (err) => {
          this.saving.set(false);
          this.problem.set(localizedProblem(this.transloco, err, 'scheduling.assignmentUpdateError'));
        },
      });
      return;
    }
    this.service
      .assignMany({ userIds: raw.userIds, ...request })
      .subscribe({
        next: (created) => {
          this.notify.success(this.transloco.translate('scheduling.assignmentsCreated', { n: created.length }));
          this.ref.close(true);
        },
        error: (err) => {
          this.saving.set(false);
          this.problem.set(localizedProblem(this.transloco, err, 'scheduling.assignmentError'));
        },
      });
  }
}
