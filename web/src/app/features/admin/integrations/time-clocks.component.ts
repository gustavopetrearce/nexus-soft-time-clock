import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { forkJoin } from 'rxjs';

import { DirectoryOptionsService, WorkSiteOption } from '../../../core/directory/directory-options.service';
import { AppDatePipe } from '../../../core/i18n/app-date.pipe';
import { ConfirmDialogComponent } from '../../../core/ui/confirm-dialog.component';
import { openDrawer } from '../../../core/ui/drawer';
import { EmptyStateComponent } from '../../../core/ui/empty-state.component';
import { LoadingBarComponent } from '../../../core/ui/loading-bar.component';
import { NotificationService } from '../../../core/ui/notification.service';
import { PageHeaderComponent } from '../../../core/ui/page-header.component';
import { localizedProblem } from '../../../core/ui/problem-detail';
import { ScrollDirective } from '../../../core/ui/scroll.directive';
import { StatusChipComponent } from '../../../core/ui/status-chip.component';
import { TimeClockFormComponent, TimeClockFormData } from './time-clock-form.component';
import { TimeClockUrlDialogComponent, TimeClockUrlDialogData } from './time-clock-url-dialog.component';
import { TimeClock, TimeClockService, TimeClockWithPath } from './time-clock.service';

/** Más de esto sin eventos ni latidos con el reloj activo = revisar su conexión. */
const SILENT_AFTER_MS = 30 * 60 * 1000;

/**
 * Relojes checadores físicos (Hikvision ISAPI, V49). Cada uno tiene una URL con clave propia y manda
 * sus marcas a un centro; la columna de último contacto delata un reloj desconectado.
 */
@Component({
  selector: 'app-time-clocks',
  standalone: true,
  imports: [
    MatButtonModule,
    MatIconModule,
    TranslocoPipe,
    AppDatePipe,
    EmptyStateComponent,
    LoadingBarComponent,
    PageHeaderComponent,
    ScrollDirective,
    StatusChipComponent,
  ],
  styles: [`td { white-space: nowrap; }`],
  template: `
    <app-loading-bar [active]="loading()" />
    <app-page-header [title]="'timeClocks.title' | transloco" [subtitle]="'timeClocks.subtitle' | transloco">
      <button mat-flat-button type="button" [disabled]="loading()" (click)="open()"><mat-icon>add</mat-icon>{{ 'timeClocks.new' | transloco }}</button>
    </app-page-header>

    @if (error()) {
      <app-empty-state tone="error" [message]="'common.loadError' | transloco" [description]="'common.loadErrorHint' | transloco">
        <button mat-stroked-button type="button" (click)="reload()">{{ 'common.retry' | transloco }}</button>
      </app-empty-state>
    } @else if (!loading() && clocks().length === 0) {
      <app-empty-state icon="fingerprint" [message]="'timeClocks.empty' | transloco" [description]="'timeClocks.emptyHint' | transloco" />
    } @else {
      <section class="nx-panel nx-panel--listado">
        <div class="nx-tabla">
          <div class="nx-tabla__scroll nx-scroll" nxScroll>
            <table>
              <thead>
                <tr>
                  <th scope="col">{{ 'common.name' | transloco }}</th>
                  <th scope="col">{{ 'timeClocks.site' | transloco }}</th>
                  <th scope="col">{{ 'common.status' | transloco }}</th>
                  <th scope="col" class="num">{{ 'timeClocks.lastSeen' | transloco }}</th>
                  <th scope="col" class="nx-col-acciones">{{ 'common.actions' | transloco }}</th>
                </tr>
              </thead>
              <tbody>
                @for (c of clocks(); track c.id) {
                  <tr>
                    <td><span class="nx-trunc">{{ c.name }}</span></td>
                    <td>{{ siteName(c.workSiteId) }}</td>
                    <td>
                      @if (!c.active) {
                        <app-status-chip status="INACTIVE" [label]="'timeClocks.inactive' | transloco" />
                      } @else if (silent(c)) {
                        <app-status-chip status="PENDING" [label]="'timeClocks.silent' | transloco" />
                      } @else {
                        <app-status-chip status="ACTIVE" [label]="'timeClocks.online' | transloco" />
                      }
                    </td>
                    <td class="num nx-text-numeric">{{ c.lastSeenAt ? (c.lastSeenAt | appDate: 'dd/MM/yyyy HH:mm') : ('timeClocks.never' | transloco) }}</td>
                    <td class="nx-col-acciones">
                      <span class="nx-acciones-fila">
                        <button mat-stroked-button type="button" [disabled]="busyId() === c.id" (click)="open(c)"><mat-icon>edit</mat-icon>{{ 'common.edit' | transloco }}</button>
                        <button mat-stroked-button type="button" [disabled]="busyId() === c.id" (click)="rotate(c)"><mat-icon>autorenew</mat-icon>{{ 'timeClocks.rotate' | transloco }}</button>
                        <button mat-stroked-button type="button" [disabled]="busyId() === c.id" (click)="remove(c)"><mat-icon>delete</mat-icon>{{ 'timeClocks.delete' | transloco }}</button>
                      </span>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </div>
      </section>
    }
  `,
})
export class TimeClocksComponent {
  private readonly service = inject(TimeClockService);
  private readonly directory = inject(DirectoryOptionsService);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);

  protected readonly clocks = signal<TimeClock[]>([]);
  protected readonly sites = signal<WorkSiteOption[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly busyId = signal<string | null>(null);

  constructor() {
    this.reload();
  }

  protected reload(): void {
    this.loading.set(true);
    this.error.set(false);
    forkJoin({ clocks: this.service.list(), sites: this.directory.workSites() }).subscribe({
      next: ({ clocks, sites }) => {
        this.clocks.set(clocks);
        this.sites.set(sites);
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  protected siteName(id: string): string {
    return this.sites().find((s) => s.id === id)?.name ?? '—';
  }

  protected silent(c: TimeClock): boolean {
    return !c.lastSeenAt || Date.now() - new Date(c.lastSeenAt).getTime() > SILENT_AFTER_MS;
  }

  protected open(clock?: TimeClock): void {
    openDrawer<TimeClockFormComponent, TimeClockFormData, TimeClockWithPath | true>(this.dialog, TimeClockFormComponent, {
      ariaLabel: this.transloco.translate(clock ? 'timeClocks.edit' : 'timeClocks.new'),
      data: { clock, sites: this.sites() },
    })
      .afterClosed()
      .subscribe((saved) => {
        if (!saved) return;
        if (saved === true) this.notify.success(this.transloco.translate('timeClocks.saved'));
        else this.showUrl(saved, false);
        this.reload();
      });
  }

  /** Nueva clave: la anterior deja de valer al instante y hay que reconfigurar el reloj. */
  protected rotate(clock: TimeClock): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: this.transloco.translate('timeClocks.rotateTitle', { name: clock.name }),
          message: this.transloco.translate('timeClocks.rotateMessage'),
          confirmText: this.transloco.translate('timeClocks.rotate'),
          color: 'warn',
        },
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) return;
        this.busyId.set(clock.id);
        this.service.rotateToken(clock.id).subscribe({
          next: (rotated) => {
            this.busyId.set(null);
            this.showUrl(rotated, true);
          },
          error: (err) => {
            this.busyId.set(null);
            this.notify.error(localizedProblem(this.transloco, err, 'errors.generic'));
          },
        });
      });
  }

  private showUrl(w: TimeClockWithPath, rotated: boolean): void {
    this.dialog.open<TimeClockUrlDialogComponent, TimeClockUrlDialogData>(TimeClockUrlDialogComponent, {
      data: { name: w.clock.name, eventPath: w.eventPath, rotated },
      disableClose: true,
    });
  }

  protected remove(clock: TimeClock): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: this.transloco.translate('timeClocks.deleteTitle', { name: clock.name }),
          message: this.transloco.translate('timeClocks.deleteMessage'),
          confirmText: this.transloco.translate('timeClocks.delete'),
          color: 'warn',
        },
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) return;
        this.busyId.set(clock.id);
        this.service.remove(clock.id).subscribe({
          next: () => {
            this.busyId.set(null);
            this.reload();
          },
          error: (err) => {
            this.busyId.set(null);
            this.notify.error(localizedProblem(this.transloco, err, 'errors.generic'));
          },
        });
      });
  }
}
