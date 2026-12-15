import { Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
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
  [/SUSPICIOUS/, 'gpp_maybe'],
  [/OVERTIME/, 'more_time'],
  [/REJECT/, 'report_problem'],
  [/PERMIT/, 'event_available'],
  [/VACATION/, 'beach_access'],
  [/INCAPACITY/, 'personal_injury'],
  [/LATE/, 'schedule'],
  [/INCIDENT/, 'check_circle'],
];

import { translateOr } from '../../core/i18n/translate-or';
import { rejectionLabel } from '../incidents/incident.labels';
import { UnreadNotificationsStore } from './unread-notifications.store';

/**
 * P33 · Notificaciones (RF-27): avisos del usuario, el más reciente primero. Las no leídas van en
 * negritas con un punto; abrir una la marca como leída y, si tiene a dónde ir (p. ej. la bandeja de
 * permisos), navega ahí. «Marcar todas como leídas» limpia la cifra del menú.
 */
@Component({
  selector: 'app-notifications',
  standalone: true,
  imports: [MatButtonModule, MatIconModule, MatPaginatorModule, TranslocoPipe, AppDatePipe, EmptyStateComponent, LoadingBarComponent, PageHeaderComponent],
  styles: [
    `
      .nx-lista { margin: var(--nx-space-0); }
      .nx-lista__fila { align-items: flex-start; }
      .nx-lista__lead { flex: none; }
      .aviso { all: unset; box-sizing: border-box; display: flex; gap: var(--nx-space-3); width: 100%; cursor: pointer; align-items: flex-start; }
      .aviso:focus-visible { outline: 2px solid var(--nx-color-action-primary); outline-offset: 2px; border-radius: var(--nx-radius-sm); }
      .aviso.leida { cursor: default; }
      .aviso.con-enlace { cursor: pointer; }
      .punto { width: 8px; height: 8px; border-radius: 50%; background: var(--nx-color-action-primary); flex: none; margin-top: 8px; }
      .fecha { white-space: nowrap; margin-left: auto; padding-left: var(--nx-space-3); }
      .acciones { display: flex; justify-content: flex-end; margin-bottom: var(--nx-space-3); }
    `,
  ],
  template: `
    <app-loading-bar [active]="loading()" />
    <app-page-header [title]="'layout.nav.notifications' | transloco" [subtitle]="'notifications.subtitle' | transloco" />

    @if (error()) {
      <app-empty-state tone="error" [message]="'common.loadError' | transloco" [description]="'common.loadErrorHint' | transloco">
        <button mat-stroked-button type="button" (click)="reload()">{{ 'common.retry' | transloco }}</button>
      </app-empty-state>
    } @else if (!loading() && notifications().length === 0) {
      <app-empty-state icon="notifications" [message]="'notifications.empty' | transloco" />
    } @else {
      <section class="nx-panel nx-panel--listado">
        @if (hasUnread()) {
          <div class="acciones">
            <button mat-button type="button" (click)="markAllRead()" data-testid="read-all">
              <mat-icon>done_all</mat-icon>{{ 'notifications.markAllRead' | transloco }}
            </button>
          </div>
        }
        <ul class="nx-lista">
          @for (n of notifications(); track n.id) {
            <li class="nx-lista__fila">
              <button type="button" class="aviso" [class.leida]="n.read && !n.link" [class.con-enlace]="!!n.link"
                      (click)="open(n)" data-testid="notification">
                <mat-icon class="nx-lista__lead" aria-hidden="true">{{ icon(n) }}</mat-icon>
                <div class="nx-lista__texto">
                  <span [class.nx-text-small-strong]="!n.read">
                    {{ title(n) }}
                    @if (!n.read) { <span class="nx-sr-only">· {{ 'notifications.unread' | transloco }}</span> }
                  </span>
                  <span class="nx-lista__secundario">{{ body(n) }}</span>
                  @if (n.link) { <span class="nx-text-small" style="color: var(--nx-color-action-primary)">{{ 'notifications.open' | transloco }}</span> }
                </div>
                @if (n.createdAt) { <span class="fecha nx-text-small nx-sec">{{ n.createdAt | appDate: 'dd/MM/yyyy HH:mm' }}</span> }
                @if (!n.read) { <span class="punto" aria-hidden="true"></span> }
              </button>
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
  private readonly unread = inject(UnreadNotificationsStore);
  private readonly router = inject(Router);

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

  protected hasUnread(): boolean {
    return this.notifications().some((n) => !n.read);
  }

  /** Abrirla la marca como leída y, si tiene a dónde ir, navega ahí. */
  protected open(n: AppNotification): void {
    if (!n.read) {
      this.notifications.update((list) => list.map((x) => (x.id === n.id ? { ...x, read: true, status: 'READ' } : x)));
      this.service.markRead(n.id).subscribe({ next: () => this.unread.refresh(), error: () => void 0 });
    }
    if (n.link) void this.router.navigateByUrl(n.link);
  }

  protected markAllRead(): void {
    this.service.markAllRead().subscribe({
      next: () => {
        this.notifications.update((list) => list.map((x) => ({ ...x, read: true, status: 'READ' })));
        this.unread.set(0);
      },
      error: () => void 0,
    });
  }

  protected onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.reload();
  }
}
