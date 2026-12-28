import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { AuthStore } from '../../core/auth/auth.store';
import { DirectoryOptionsService } from '../../core/directory/directory-options.service';
import { translocoTesting } from '../../core/i18n/transloco-testing';
import { Me } from '../../core/models/auth.models';
import { PageResponse } from '../../core/models/common.models';
import { PermitDialogComponent } from './permit-dialog.component';
import { Permit } from './permit.models';
import { PermitService } from './permit.service';
import { PermitsComponent } from './permits.component';

function permit(id: string, partial: Partial<Permit>): Permit {
  return {
    id, userId: 'otra', userName: id, type: 'ABSENCE', reason: 'PERSONAL', startDate: '2026-01-05', endDate: '2026-01-06', days: 2,
    status: 'PENDING', payStatus: 'PENDING_REVIEW', createdAt: '', ...partial,
  };
}

describe('Permisos · nadie decide lo suyo', () => {
  beforeAll(() => registerLocaleData(localeEs));

  function configure(permits: Permit[] = []) {
    const service = jasmine.createSpyObj<PermitService>('PermitService', ['list']);
    service.list.and.returnValue(of({ content: permits, totalElements: permits.length } as PageResponse<Permit>));
    const employees = ['yo', 'otra'].map((id) => ({ id, fullName: id, employeeCode: null }));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: PermitService, useValue: service },
        { provide: DirectoryOptionsService, useValue: { employees: () => of(employees) } },
        { provide: MatDialogRef, useValue: {} },
        provideRouter([]),
        provideNoopAnimations(),
      ],
    });
    TestBed.inject(AuthStore).setUser({ userId: 'yo', permissions: ['permit:manage', 'permit:pay'] } as unknown as Me);
  }

  it('el permiso propio no muestra aprobar, rechazar, goce ni cancelar; el de otra persona sí', () => {
    configure([
      permit('a', { userId: 'yo' }),
      permit('b', {}),
      permit('c', { userId: 'yo', status: 'APPROVED' }),
      permit('d', { status: 'APPROVED' }),
    ]);
    const fixture = TestBed.createComponent(PermitsComponent);
    fixture.detectChanges();
    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr'));
    expect(rows.map((r) => r.querySelectorAll('button').length)).toEqual([0, 2, 0, 2]);
  });

  it('al registrar una incapacidad no se ofrece a quien la registra', () => {
    configure();
    const fixture = TestBed.createComponent(PermitDialogComponent);
    expect(fixture.componentInstance['users']().map((u) => u.id)).toEqual(['otra']);
  });
});
