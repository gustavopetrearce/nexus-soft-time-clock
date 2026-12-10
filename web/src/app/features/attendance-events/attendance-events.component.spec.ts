import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { of } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { AttendanceEventsComponent } from './attendance-events.component';
import { AttendanceEventsService } from './attendance-events.service';

describe('AttendanceEventsComponent · filtro desde el Panel', () => {
  beforeAll(() => registerLocaleData(localeEs));

  function setup(query: Record<string, string>) {
    const service = jasmine.createSpyObj<AttendanceEventsService>('AttendanceEventsService', ['list']);
    service.list.and.returnValue(of([]));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: AttendanceEventsService, useValue: service },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
        provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations(),
      ],
    });
    const fixture = TestBed.createComponent(AttendanceEventsComponent);
    fixture.detectChanges();
    return { service, el: fixture.nativeElement as HTMLElement };
  }

  it('?from=&to=&status= carga ese día con el estado ya filtrado', () => {
    const { service, el } = setup({ from: '2026-12-10', to: '2026-12-10', status: 'REJECTED' });
    expect(service.list).toHaveBeenCalledWith('2026-12-10', '2026-12-10');
    expect(el.textContent).toContain('(1)');
  });

  it('sin parámetros usa la quincena y ningún filtro', () => {
    const { service } = setup({});
    expect(service.list).toHaveBeenCalledTimes(1);
    expect(service.list.calls.mostRecent().args[0]).not.toBe('');
  });

  it('ignora valores inválidos', () => {
    const { service, el } = setup({ from: 'x', to: '2026-12-10', status: 'DROP' });
    expect(service.list.calls.mostRecent().args[0]).not.toBe('x');
    expect(el.textContent).not.toContain('(1)');
  });
});
