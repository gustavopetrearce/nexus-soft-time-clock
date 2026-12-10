import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { PeopleComponent } from './people.component';
import { Person } from './people.models';
import { PeopleService } from './people.service';

function person(id: string, partial: Partial<Person> = {}): Person {
  return {
    id, email: `${id}@demo.com`, firstName: id, lastName: 'X', fullName: `${id} X`, status: 'ACTIVE', roles: ['EMPLOYEE'],
    pendingVacations: 0, yearsOfService: 1, isBirthdayToday: false, isAnniversaryToday: false, ...partial,
  };
}

describe('PeopleComponent · recuadros como filtro', () => {
  function setup() {
    const service = jasmine.createSpyObj<PeopleService>('PeopleService', ['list']);
    service.list.and.returnValue(of([person('ana', { isBirthdayToday: true }), person('beto', { pendingVacations: 2 }), person('caro')]));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: PeopleService, useValue: service }, provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(PeopleComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const tiles = () => Array.from(el.querySelectorAll<HTMLButtonElement>('.nx-kpis button.nx-kpi'));
    const rows = () => el.querySelectorAll('tbody tr').length;
    return { fixture, tiles, rows };
  }

  it('«Cumpleaños de hoy» deja solo a quien cumple; otro clic lo quita', () => {
    const { fixture, tiles, rows } = setup();
    expect(rows()).toBe(3);
    tiles()[1].click();
    fixture.detectChanges();
    expect(rows()).toBe(1);
    expect(tiles()[1].getAttribute('aria-pressed')).toBe('true');
    tiles()[1].click();
    fixture.detectChanges();
    expect(rows()).toBe(3);
  });

  it('«Vacaciones» filtra y «Personas» vuelve a mostrar a todos', () => {
    const { fixture, tiles, rows } = setup();
    tiles()[2].click();
    fixture.detectChanges();
    expect(rows()).toBe(1);
    tiles()[0].click();
    fixture.detectChanges();
    expect(rows()).toBe(3);
  });
});
