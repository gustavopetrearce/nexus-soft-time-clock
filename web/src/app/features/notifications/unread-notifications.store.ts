import { Injectable, inject, signal } from '@angular/core';

import { NotificationsService } from './notifications.service';

/** Notificaciones sin leer, para la cifra del menú. {@code null} = no se pinta. */
@Injectable({ providedIn: 'root' })
export class UnreadNotificationsStore {
  private readonly service = inject(NotificationsService);

  readonly count = signal<number | null>(null);

  refresh(): void {
    this.service.unreadCount().subscribe({ next: (r) => this.count.set(r.unread), error: () => void 0 });
  }

  set(n: number): void {
    this.count.set(n);
  }

  clear(): void {
    this.count.set(null);
  }
}
