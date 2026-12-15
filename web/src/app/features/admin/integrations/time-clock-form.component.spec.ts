import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { TimeClockFormComponent } from './time-clock-form.component';
import { TimeClock, TimeClockService } from './time-clock.service';

describe('TimeClockFormComponent', () => {
  it('limpia los datos y separa las IPs por coma, espacio o punto y coma', () => {
    const service = jasmine.createSpyObj<TimeClockService>('TimeClockService', ['create', 'update']);
    service.create.and.returnValue(of({} as TimeClock));
    const ref = jasmine.createSpyObj('MatDialogRef', ['close']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: TimeClockService, useValue: service },
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: { sites: [{ id: 's-1', code: 'P', name: 'Planta' }] } },
      ],
    });
    const c = TestBed.createComponent(TimeClockFormComponent).componentInstance as unknown as Record<string, any>;

    c['form'].setValue({ name: ' Entrada ', serialNumber: ' CQZ123 ', workSiteId: 's-1', allowedIps: '10.0.0.5, 10.0.0.6;  2001:db8::1', active: true });
    c['save']();

    expect(service.create).toHaveBeenCalledOnceWith({
      name: 'Entrada',
      serialNumber: 'CQZ123',
      workSiteId: 's-1',
      allowedIps: ['10.0.0.5', '10.0.0.6', '2001:db8::1'],
      active: true,
    });
    expect(ref.close).toHaveBeenCalledWith(true);
  });
});
