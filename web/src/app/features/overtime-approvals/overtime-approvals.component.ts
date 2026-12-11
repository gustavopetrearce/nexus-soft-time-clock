import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { AppDatePipe } from '../../core/i18n/app-date.pipe';
import { AlertComponent } from '../../core/ui/alert.component';
import { EmptyStateComponent } from '../../core/ui/empty-state.component';
import { LoadingBarComponent } from '../../core/ui/loading-bar.component';
import { NotificationService } from '../../core/ui/notification.service';
import { PageHeaderComponent } from '../../core/ui/page-header.component';
import { localizedProblem } from '../../core/ui/problem-detail';
import { OvertimeApproval, OvertimeDecision, OvertimeStatusFilter } from './overtime-approval.models';
import { OvertimeApprovalService } from './overtime-approval.service';
import { PendingOvertimeStore } from './pending-overtime.store';

function isoDay(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/** «1 h 30 min», «45 min»: el extra se decide en minutos y se lee mejor así. */
export function formatMinutes(m: number | null | undefined): string {
  if (m == null) return '—';
  const h = Math.floor(m / 60);
  const r = m % 60;
  if (h === 0) return `${r} min`;
  return r === 0 ? `${h} h` : `${h} h ${r} min`;
}

/**
 * Bandeja de aprobación del tiempo extra (V44). Aparecen las jornadas con extra de los centros o
 * empresas que exigen aprobarlo; lo pendiente o rechazado no se paga. Se decide de una en una
 * (pudiendo aprobar menos minutos) o varias a la vez, con una nota opcional.
 */
@Component({
  selector: 'app-overtime-approvals',
  standalone: true,
  imports: [
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoPipe,
    AppDatePipe,
    AlertComponent,
    EmptyStateComponent,
    LoadingBarComponent,
    PageHeaderComponent,
  ],
  styles: [
    `
      .filtros { display: flex; flex-wrap: wrap; gap: var(--nx-space-gap-inline); align-items: center; }
      .filtros mat-form-field { width: 170px; }
      .acciones { display: flex; flex-wrap: wrap; gap: var(--nx-space-gap-inline); align-items: center; }
      .acciones mat-form-field { flex: 1 1 260px; }
      .min { width: 90px; }
      td .nx-text-caption { display: block; }
      .fila-acciones { display: flex; gap: 2px; justify-content: flex-end; }
    `,
  ],
  template: `
    <app-page-header [title]="'layout.nav.overtimeApprovals' | transloco" />
    <app-loading-bar [active]="loading()" />
    <p class="nx-text-small nx-sec">{{ 'overtimeApprovals.text' | transloco }}</p>

    <section class="nx-panel">
      <div class="filtros">
        <mat-form-field appearance="outline">
          <mat-label>{{ 'overtimeApprovals.from' | transloco }}</mat-label>
          <input matInput type="date" [ngModel]="from()" (ngModelChange)="from.set($event); load()" />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ 'overtimeApprovals.to' | transloco }}</mat-label>
          <input matInput type="date" [ngModel]="to()" (ngModelChange)="to.set($event); load()" />
        </mat-form-field>
        <mat-button-toggle-group [ngModel]="status()" (ngModelChange)="status.set($event); load()"
                                 [attr.aria-label]="'common.status' | transloco">
          @for (s of statuses; track s) {
            <mat-button-toggle [value]="s">{{ ('overtimeApprovals.status.' + s) | transloco }}</mat-button-toggle>
          }
        </mat-button-toggle-group>
      </div>
    </section>

    @if (error()) { <app-alert tone="error">{{ error() }}</app-alert> }

    @if (rows().length) {
      @if (pendingRows().length) {
        <section class="nx-panel acciones">
          <mat-form-field appearance="outline">
            <mat-label>{{ 'overtimeApprovals.note' | transloco }}</mat-label>
            <input matInput maxlength="500" [ngModel]="note()" (ngModelChange)="note.set($event)" />
          </mat-form-field>
          <button mat-flat-button color="primary" type="button" [disabled]="busy() || !selected().size"
                  (click)="decideSelected('APPROVED')" data-testid="approve-selected">
            <mat-icon>check</mat-icon>{{ 'overtimeApprovals.approveSelected' | transloco: { n: selected().size } }}
          </button>
          <button mat-stroked-button type="button" [disabled]="busy() || !selected().size"
                  (click)="decideSelected('REJECTED')" data-testid="reject-selected">
            <mat-icon>close</mat-icon>{{ 'overtimeApprovals.rejectSelected' | transloco: { n: selected().size } }}
          </button>
        </section>
      }

      <section class="nx-panel nx-panel--listado">
        <div class="nx-tabla">
          <div class="nx-tabla__scroll nx-scroll">
            <table>
              <thead>
                <tr>
                  <th scope="col">
                    @if (pendingRows().length) {
                      <mat-checkbox [checked]="allSelected()" [indeterminate]="someSelected()" (change)="toggleAll()"
                                    [attr.aria-label]="'overtimeApprovals.selectAll' | transloco" />
                    }
                  </th>
                  <th scope="col">{{ 'common.name' | transloco }}</th>
                  <th scope="col">{{ 'overtimeApprovals.site' | transloco }}</th>
                  <th scope="col">{{ 'overtimeApprovals.day' | transloco }}</th>
                  <th scope="col" class="num">{{ 'overtimeApprovals.outside' | transloco }}</th>
                  <th scope="col" class="num">{{ 'overtimeApprovals.payable' | transloco }}</th>
                  <th scope="col">{{ 'common.status' | transloco }}</th>
                  <th scope="col" class="num">{{ 'overtimeApprovals.approved' | transloco }}</th>
                  <th scope="col"><span class="nx-sr-only">{{ 'common.actions' | transloco }}</span></th>
                </tr>
              </thead>
              <tbody>
                @for (r of rows(); track r.entryRecordId) {
                  <tr data-testid="overtime-row">
                    <td>
                      @if (r.status === 'PENDING') {
                        <mat-checkbox [checked]="selected().has(r.entryRecordId)" (change)="toggle(r.entryRecordId)"
                                      [attr.aria-label]="r.employeeName" />
                      }
                    </td>
                    <td>
                      <span class="nx-trunc">{{ r.employeeName }}</span>
                      <span class="nx-text-caption nx-text-code">{{ r.employeeNumber }}</span>
                    </td>
                    <td>{{ r.workCenter || '—' }}</td>
                    <td>
                      {{ r.workDate | appDate: 'dd/MM/yyyy' }}
                      <span class="nx-text-caption">{{ r.entryAt | appDate: 'HH:mm' }} – {{ r.exitAt | appDate: 'HH:mm' }}</span>
                    </td>
                    <td class="num nx-text-numeric">{{ fmt(r.outsideMinutes) }}</td>
                    <td class="num nx-text-numeric"><b>{{ fmt(r.payableMinutes) }}</b></td>
                    <td>
                      <span class="nx-chip nx-chip--{{ tone(r.status) }}">{{ ('overtimeApprovals.status.' + r.status) | transloco }}</span>
                      @if (r.decidedBy) {
                        <span class="nx-text-caption">{{ r.decidedBy }} · {{ r.decidedAt | appDate: 'dd/MM HH:mm' }}</span>
                      }
                      @if (r.note) { <span class="nx-text-caption">«{{ r.note }}»</span> }
                    </td>
                    <td class="num">
                      @if (r.status === 'PENDING') {
                        <input class="min nx-text-numeric" type="number" min="1" [max]="r.payableMinutes"
                               [ngModel]="minutesFor(r)" (ngModelChange)="setMinutes(r, $event)"
                               [attr.aria-label]="'overtimeApprovals.minutesToApprove' | transloco" />
                      } @else {
                        <span class="nx-text-numeric">{{ fmt(r.approvedMinutes) }}</span>
                      }
                    </td>
                    <td>
                      <div class="fila-acciones">
                        @if (r.status !== 'APPROVED') {
                          <button mat-icon-button type="button" [disabled]="busy()" (click)="approveOne(r)"
                                  [attr.aria-label]="'overtimeApprovals.approve' | transloco" data-testid="approve-one">
                            <mat-icon>check_circle</mat-icon>
                          </button>
                        }
                        @if (r.status !== 'REJECTED') {
                          <button mat-icon-button type="button" [disabled]="busy()" (click)="rejectOne(r)"
                                  [attr.aria-label]="'overtimeApprovals.reject' | transloco">
                            <mat-icon>cancel</mat-icon>
                          </button>
                        }
                      </div>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </div>
      </section>
    } @else if (!loading() && !error()) {
      <app-empty-state icon="more_time" [message]="('overtimeApprovals.empty.' + status()) | transloco"
                       [description]="'overtimeApprovals.emptyHint' | transloco" />
    }
  `,
})
export class OvertimeApprovalsComponent {
  private readonly service = inject(OvertimeApprovalService);
  private readonly pending = inject(PendingOvertimeStore);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);

  protected readonly statuses: readonly OvertimeStatusFilter[] = ['PENDING', 'APPROVED', 'REJECTED', 'ALL'];

  protected readonly from = signal(isoDay(new Date(Date.now() - 30 * 86_400_000)));
  protected readonly to = signal(isoDay(new Date()));
  protected readonly status = signal<OvertimeStatusFilter>('PENDING');
  protected readonly note = signal('');

  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly rows = signal<OvertimeApproval[]>([]);
  protected readonly selected = signal<Set<string>>(new Set());
  private readonly minutes = signal<Record<string, number>>({});

  protected readonly pendingRows = computed(() => this.rows().filter((r) => r.status === 'PENDING'));
  protected readonly allSelected = computed(
    () => this.pendingRows().length > 0 && this.pendingRows().every((r) => this.selected().has(r.entryRecordId)),
  );
  protected readonly someSelected = computed(() => this.selected().size > 0 && !this.allSelected());

  protected readonly fmt = formatMinutes;

  constructor() {
    this.load();
  }

  protected load(): void {
    if (!this.from() || !this.to()) return;
    this.loading.set(true);
    this.error.set(null);
    this.service.list(this.from(), this.to(), this.status()).subscribe({
      next: (rows) => {
        this.rows.set(rows);
        this.selected.set(new Set());
        this.minutes.set({});
        this.loading.set(false);
      },
      error: (e) => {
        this.rows.set([]);
        this.loading.set(false);
        this.error.set(localizedProblem(this.transloco, e, 'overtimeApprovals.loadError'));
      },
    });
  }

  protected tone(status: string): string {
    return status === 'APPROVED' ? 'success' : status === 'REJECTED' ? 'error' : 'warning';
  }

  protected toggle(id: string): void {
    this.selected.update((s) => {
      const next = new Set(s);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  protected toggleAll(): void {
    this.selected.set(this.allSelected() ? new Set() : new Set(this.pendingRows().map((r) => r.entryRecordId)));
  }

  protected minutesFor(r: OvertimeApproval): number {
    return this.minutes()[r.entryRecordId] ?? r.payableMinutes;
  }

  protected setMinutes(r: OvertimeApproval, value: number): void {
    this.minutes.update((m) => ({ ...m, [r.entryRecordId]: Number(value) }));
  }

  protected approveOne(r: OvertimeApproval): void {
    const m = r.status === 'PENDING' ? this.minutesFor(r) : r.payableMinutes;
    this.send({
      entryRecordIds: [r.entryRecordId],
      decision: 'APPROVED',
      ...(m !== r.payableMinutes ? { approvedMinutes: m } : {}),
    });
  }

  protected rejectOne(r: OvertimeApproval): void {
    this.send({ entryRecordIds: [r.entryRecordId], decision: 'REJECTED' });
  }

  protected decideSelected(decision: 'APPROVED' | 'REJECTED'): void {
    this.send({ entryRecordIds: [...this.selected()], decision });
  }

  private send(decision: OvertimeDecision): void {
    const note = this.note().trim();
    this.busy.set(true);
    this.service.decide(note ? { ...decision, note } : decision).subscribe({
      next: (done) => {
        this.busy.set(false);
        this.note.set('');
        this.notify.success(
          this.transloco.translate(
            decision.decision === 'APPROVED' ? 'overtimeApprovals.approvedOk' : 'overtimeApprovals.rejectedOk',
            { n: done.length },
          ),
        );
        this.pending.refresh();
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.notify.error(localizedProblem(this.transloco, e, 'overtimeApprovals.saveError'));
      },
    });
  }
}
