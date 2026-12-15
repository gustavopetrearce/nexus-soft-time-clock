import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { TranslocoPipe } from '@jsverse/transloco';

import { AppDatePipe } from '../../core/i18n/app-date.pipe';
import { PAGE_SIZE_OPTIONS, pageSizePreference } from '../../core/ui/catalog';
import { EmptyStateComponent } from '../../core/ui/empty-state.component';
import { LoadingBarComponent } from '../../core/ui/loading-bar.component';
import { PageHeaderComponent } from '../../core/ui/page-header.component';
import { AppNotification } from './notification.models';
import { NotificationsService } from './notifications.service';

/** Ícono por tipo de notificación; los tipos que no se reconocen usan la campana. */
const ICON_BY_TYPE: readonly [RegExp, string][] = [
  [/REJECT/, 'report_problem'],
  [/VACATION/, 'beach_access'],
  [/PERMIT/, 'event_busy'],
  [/INCAPACITY/, 'personal_injury'],
  [/LATE/, 'schedule'],
  [/INCIDENT/, 'check_circle'],
];

/**
 * P33 · Notificaciones (RF-27): lista del usuario, la más reciente primero y sin acciones. Las no
 * leídas llevan el título en text-small-strong.
 */
import { translateOr } from '../../core/i18n/translate-or';
import { rejectionLabel } from '../incidents/incident.labels';
@Component({
  selector: 'app-notifications',
  standalone: true,
  imports: [AppDatePipe, MatButtonModule, MatIconModule, MatPaginatorModule, TranslocoPipe, EmptyStateComponent, LoadingBarComponent, PageHeaderComponent],
  styles: [
    `
      .nx-lista { margin: var(--nx-space-0); }
      .nx-lista__fila { align-items: flex-start; }
      .nx-lista__lead { flex: none; }
    `,
  ],
  template: `
    <app-loading-bar [active]="loading()" />
    <app-page-header [title]="'layout.nav.notifications' | transloco" />

    @if (error()) {
      <app-empty-state tone="error" [message]="'common.loadError' | transloco" [description]="'common.loadErrorHint' | transloco">
        <button mat-stroked-button type="button" (click)="reload()">{{ 'common.retry' | transloco }}</button>
      </app-empty-state>
    } @else if (!loading() && notifications().length === 0) {
      <app-empty-state icon="notifications" [message]="'notifications.empty' | transloco" />
    } @else {
      <section class="nx-panel nx-panel--listado">
        <ul class="nx-lista">
          @for (n of notifications(); track n.id) {
            <li class="nx-lista__fila">
              <mat-icon class="nx-lista__lead" aria-hidden="true">{{ icon(n) }}</mat-icon>
              <div class="nx-lista__texto">
                <span [class.nx-text-small-strong]="n.status !== 'READ'">
                  {{ title(n) }}
                  @if (n.status !== 'READ') { <span class="nx-sr-only">· {{ 'notifications.unread' | transloco }}</span> }
                </span>
                <span class="nx-lista__secundario">{{ body(n) }}</span>
                @if (n.createdAt) {
                  <span class="nx-lista__secundario nx-text-numeric">{{ n.createdAt | appDate: 'dd/MM/yyyy HH:mm' }}</span>
                }
              </div>
            </li>
          }
        </ul>
        <mat-paginator
          [length]="total()"
          [pageSize]="size()"
          [pageIndex]="page()"
          [pageSizeOptions]="pageSizeOptions"
          (page)="onPage($event)"
        />
      </section>
    }
  `,
})
export class NotificationsComponent {
  private readonly service = inject(NotificationsService);

  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly notifications = signal<AppNotification[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);

  protected readonly page = signal(0);
  protected readonly size = pageSizePreference('notifications');
  protected readonly total = signal(0);

  constructor() {
    this.reload();
  }

  protected reload(): void {
    this.loading.set(true);
    this.error.set(false);
    this.service.mine(this.page(), this.size()).subscribe({
      next: (result) => {
        this.notifications.set(result.content);
        this.total.set(result.totalElements);
        this.loading.set(false);
        // Se muestran como llegaron (las no leídas en negritas) y se marcan leídas para la próxima vez.
        if (result.content.some((n) => n.status !== 'READ')) this.service.markAllRead().subscribe();
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  /** El servidor guarda título y cuerpo en español con el código del motivo; se traducen por tipo. */
  protected title(n: AppNotification): string {
    return translateOr(`notifications.types.${n.type}.title`, n.title);
  }

  protected body(n: AppNotification): string {
    if (n.type === 'ATTENDANCE_REJECTED') {
      const code = /:\s*([A-Z][A-Z0-9_]+)\s*$/.exec(n.body ?? '')?.[1];
      if (code) return translateOr('notifications.types.ATTENDANCE_REJECTED.body', n.body, { reason: rejectionLabel(code) });
    }
    return n.body;
  }

  protected icon(n: AppNotification): string {
    return ICON_BY_TYPE.find(([pattern]) => pattern.test(n.type ?? ''))?.[1] ?? 'notifications';
  }

  protected onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.reload();
  }
}
