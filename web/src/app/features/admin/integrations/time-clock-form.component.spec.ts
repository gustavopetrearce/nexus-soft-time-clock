import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { TimeClockFormComponent } from './time-clock-form.component';
import { TimeClockService, TimeClockWithPath } from './time-clock.service';

describe('TimeClockFormComponent', () => {
  it('limpia los datos, separa las IPs y al crear devuelve la ruta para mostrarla', () => {
    const created = { clock: { id: 'c-1' }, eventPath: '/api/v1/clock-events/abc' } as TimeClockWithPath;
    const service = jasmine.createSpyObj<TimeClockService>('TimeClockService', ['create', 'update']);
    service.create.and.returnValue(of(created));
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

    c['form'].setValue({ name: ' Entrada ', workSiteId: 's-1', allowedIps: '10.0.0.5, 10.0.0.6;  2001:db8::1', active: true });
    c['save']();

    expect(service.create).toHaveBeenCalledOnceWith({
      name: 'Entrada',
      workSiteId: 's-1',
      allowedIps: ['10.0.0.5', '10.0.0.6', '2001:db8::1'],
      active: true,
    });
    expect(ref.close).toHaveBeenCalledWith(created);
  });
});
