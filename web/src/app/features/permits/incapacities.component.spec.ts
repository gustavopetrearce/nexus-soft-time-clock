import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { IncapacitiesComponent } from './incapacities.component';
import { Permit } from './permit.models';
import { PermitService } from './permit.service';

function permit(id: string, partial: Partial<Permit>): Permit {
  return {
    id, userId: id, userName: id, type: 'ABSENCE', reason: 'INCAPACIDAD', startDate: '2026-01-05', endDate: '2026-01-06', days: 2,
    status: 'APPROVED', payStatus: 'WITH_PAY', ...partial,
  } as Permit;
}

describe('IncapacitiesComponent · recuadros de goce como filtro', () => {
  beforeAll(() => registerLocaleData(localeEs));

  function setup() {
    const service = jasmine.createSpyObj<PermitService>('PermitService', ['incapacities']);
    service.incapacities.and.returnValue(of([
      permit('a', { payStatus: 'WITH_PAY' }),
      permit('b', { payStatus: 'WITH_PAY' }),
      permit('c', { payStatus: 'WITHOUT_PAY' }),
      permit('d', { payStatus: 'WITH_PAY', status: 'CANCELLED' }),
    ]));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: PermitService, useValue: service }, provideRouter([]), provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(IncapacitiesComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const tiles = () => Array.from(el.querySelectorAll<HTMLButtonElement>('.nx-kpis button.nx-kpi'));
    const value = (i: number) => tiles()[i].querySelector('.nx-kpi__valor')!.textContent!.trim();
    const rows = () => el.querySelectorAll('tbody tr').length;
    return { fixture, tiles, value, rows };
  }

  it('«Con goce» deja las aprobadas con goce y los demás recuadros conservan su cifra', () => {
    const { fixture, tiles, value, rows } = setup();
    expect(rows()).toBe(4);
    tiles()[2].click();
    fixture.detectChanges();
    expect(rows()).toBe(2);
    expect(tiles()[2].getAttribute('aria-pressed')).toBe('true');
    expect(value(2)).toBe('2');
    expect(value(3)).toBe('1');
  });

  it('otro clic, o «Total», quita el filtro', () => {
    const { fixture, tiles, rows } = setup();
    tiles()[3].click();
    fixture.detectChanges();
    expect(rows()).toBe(1);
    tiles()[3].click();
    fixture.detectChanges();
    expect(rows()).toBe(4);
    tiles()[2].click();
    tiles()[0].click();
    fixture.detectChanges();
    expect(rows()).toBe(4);
  });
});
