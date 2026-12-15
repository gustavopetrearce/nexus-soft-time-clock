import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { AppNotification } from './notification.models';
import { NotificationsComponent } from './notifications.component';
import { NotificationsService } from './notifications.service';
import { UnreadNotificationsStore } from './unread-notifications.store';

describe('NotificationsComponent · avisos del usuario', () => {
  beforeAll(() => registerLocaleData(localeEs));

  const aviso = (id: string, read: boolean, link: string | null): AppNotification => ({
    id, channel: 'INAPP', type: 'PERMIT_REQUESTED', title: 'Nueva solicitud de permiso',
    body: 'Ada Lovelace solicita entrada tarde', status: read ? 'READ' : 'SENT', read, link,
    createdAt: '2026-09-07T15:00:00Z',
  });

  function setup(items: AppNotification[]) {
    const service = jasmine.createSpyObj<NotificationsService>('NotificationsService',
      ['mine', 'markRead', 'markAllRead', 'unreadCount']);
    service.mine.and.returnValue(of({ content: items, totalElements: items.length, page: 0, size: 20, totalPages: 1 }));
    service.markRead.and.returnValue(of(undefined as void));
    service.markAllRead.and.returnValue(of(undefined as void));
    const store = jasmine.createSpyObj<UnreadNotificationsStore>('UnreadNotificationsStore', ['refresh', 'set', 'clear']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: NotificationsService, useValue: service },
        { provide: UnreadNotificationsStore, useValue: store },
      ],
    });
    const router = TestBed.inject(Router);
    spyOn(router, 'navigateByUrl').and.resolveTo(true);
    const fixture = TestBed.createComponent(NotificationsComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, service, store, router };
  }

  it('abrir un aviso lo marca como leído y lleva a donde se atiende', () => {
    const { fixture, el, service, router } = setup([aviso('n1', false, '/permits')]);
    el.querySelector<HTMLButtonElement>('[data-testid="notification"]')!.click();
    fixture.detectChanges();

    expect(service.markRead).toHaveBeenCalledWith('n1');
    expect(router.navigateByUrl).toHaveBeenCalledWith('/permits');
    expect(el.querySelector('[data-testid="read-all"]')).toBeNull();
  });

  it('marca todas como leídas y limpia la cifra del menú', () => {
    const { fixture, el, service, store } = setup([aviso('n1', false, null), aviso('n2', true, null)]);
    el.querySelector<HTMLButtonElement>('[data-testid="read-all"]')!.click();
    fixture.detectChanges();

    expect(service.markAllRead).toHaveBeenCalled();
    expect(store.set).toHaveBeenCalledWith(0);
    expect(el.querySelector('[data-testid="read-all"]')).toBeNull();
  });

  it('un aviso ya leído y sin enlace no llama al servidor', () => {
    const { el, service, router } = setup([aviso('n2', true, null)]);
    el.querySelector<HTMLButtonElement>('[data-testid="notification"]')!.click();
    expect(service.markRead).not.toHaveBeenCalled();
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });
});
