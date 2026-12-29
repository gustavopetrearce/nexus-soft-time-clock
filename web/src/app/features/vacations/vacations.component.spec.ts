import { registerLocaleData } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';

import { AuthStore } from '../../core/auth/auth.store';
import { translocoTesting } from '../../core/i18n/transloco-testing';
import { Me } from '../../core/models/auth.models';
import { PageResponse } from '../../core/models/common.models';
import { NotificationService } from '../../core/ui/notification.service';
import { VacationRequest } from './vacation.models';
import { VacationService } from './vacation.service';
import { VacationsComponent } from './vacations.component';

function request(id: string, partial: Partial<VacationRequest>): VacationRequest {
  return { id, userId: 'otra', userName: id, startDate: '2026-01-05', endDate: '2026-01-06', days: 2, status: 'PENDING', createdAt: '', ...partial };
}

describe('VacationsComponent · nadie decide lo suyo', () => {
  beforeAll(() => registerLocaleData(localeEs));

  function setup(requests: VacationRequest[]) {
    const service = jasmine.createSpyObj<VacationService>('VacationService', ['list', 'resolve']);
    service.list.and.returnValue(of({ content: requests, totalElements: requests.length } as PageResponse<VacationRequest>));
    const notify = jasmine.createSpyObj<NotificationService>('NotificationService', ['success', 'error']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: VacationService, useValue: service },
        { provide: NotificationService, useValue: notify },
        provideNoopAnimations(),
      ],
    });
    TestBed.inject(AuthStore).setUser({ userId: 'yo', permissions: ['vacation:approve'] } as unknown as Me);
    const fixture = TestBed.createComponent(VacationsComponent);
    fixture.detectChanges();
    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr'));
    const buttons = (i: number) => Array.from(rows[i].querySelectorAll('button'));
    return { service, notify, buttons };
  }

  it('la solicitud propia no muestra aprobar ni rechazar; la de otra persona sí', () => {
    const { buttons } = setup([request('a', { userId: 'yo' }), request('b', {})]);
    expect(buttons(0).length).toBe(0);
    expect(buttons(1).length).toBe(2);
  });

  it('la cancelación propia no se puede aceptar ni denegar; la de otra persona sí', () => {
    const cancel: Partial<VacationRequest> = { status: 'APPROVED', cancelRequestStatus: 'PENDING' };
    const { buttons } = setup([request('a', { ...cancel, userId: 'yo' }), request('b', cancel)]);
    expect(buttons(0).length).toBe(0);
    expect(buttons(1).length).toBe(2);
  });

  it('si el servidor rechaza la decisión, muestra su motivo', () => {
    const { service, notify, buttons } = setup([request('b', {})]);
    const detail = 'Solo el supervisor del departamento del colaborador puede decidir sus vacaciones.';
    service.resolve.and.returnValue(throwError(() => new HttpErrorResponse({ status: 403, error: { code: 'DEPARTMENT_SCOPE', detail } })));
    buttons(0)[1].click();
    expect(notify.error).toHaveBeenCalledOnceWith(detail);
  });
});
