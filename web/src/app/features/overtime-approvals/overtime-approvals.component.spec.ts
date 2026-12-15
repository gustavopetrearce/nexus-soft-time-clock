import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { OvertimeApproval } from './overtime-approval.models';
import { OvertimeApprovalService } from './overtime-approval.service';
import { OvertimeApprovalsComponent, formatMinutes } from './overtime-approvals.component';
import { PendingOvertimeStore } from './pending-overtime.store';

describe('OvertimeApprovalsComponent · bandeja de tiempo extra', () => {
  // Las fechas salen en español: sin esto solo pasa si otra prueba ya registró el locale.
  beforeAll(() => registerLocaleData(localeEs));

  const row = (id: string, payable: number): OvertimeApproval => ({
    entryRecordId: id, userId: 'u-' + id, employeeNumber: 'E-' + id, employeeName: 'Persona ' + id,
    workCenter: 'Planta', workDate: '2026-08-24', entryAt: '2026-08-24T09:00:00Z', exitAt: '2026-08-24T19:30:00Z',
    outsideMinutes: payable, payableMinutes: payable, status: 'PENDING', approvedMinutes: null,
    note: null, decidedBy: null, decidedAt: null,
  });

  function setup(rows: OvertimeApproval[]) {
    const service = jasmine.createSpyObj<OvertimeApprovalService>('OvertimeApprovalService',
      ['list', 'pendingCount', 'decide']);
    service.list.and.returnValue(of(rows));
    service.decide.and.returnValue(of([]));
    const store = jasmine.createSpyObj<PendingOvertimeStore>('PendingOvertimeStore', ['refresh', 'clear']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: OvertimeApprovalService, useValue: service },
        { provide: PendingOvertimeStore, useValue: store },
        provideNoopAnimations(),
      ],
    });
    const fixture = TestBed.createComponent(OvertimeApprovalsComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, service, store };
  }

  it('formatea los minutos en horas y minutos', () => {
    expect(formatMinutes(45)).toBe('45 min');
    expect(formatMinutes(60)).toBe('1 h');
    expect(formatMinutes(90)).toBe('1 h 30 min');
  });

  it('carga los pendientes y aprueba uno con los minutos ajustados', async () => {
    const { fixture, el, service, store } = setup([row('a', 90)]);
    expect(service.list).toHaveBeenCalledWith(jasmine.any(String), jasmine.any(String), 'PENDING');
    expect(el.querySelectorAll('[data-testid="overtime-row"]').length).toBe(1);

    const input = el.querySelector<HTMLInputElement>('input.min')!;
    input.value = '60';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
    el.querySelector<HTMLButtonElement>('[data-testid="approve-one"]')!.click();

    expect(service.decide).toHaveBeenCalledWith({ entryRecordIds: ['a'], decision: 'APPROVED', approvedMinutes: 60 });
    expect(store.refresh).toHaveBeenCalled();
  });

  it('aprueba varios seleccionados a la vez', () => {
    const { fixture, el, service } = setup([row('a', 30), row('b', 60)]);
    el.querySelector<HTMLInputElement>('thead mat-checkbox input')!.click();
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('[data-testid="approve-selected"]')!.click();

    expect(service.decide).toHaveBeenCalledWith({ entryRecordIds: ['a', 'b'], decision: 'APPROVED' });
  });
});
