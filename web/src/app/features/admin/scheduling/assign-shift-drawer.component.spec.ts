import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import { DirectoryOptionsService, EmployeeOption } from '../../../core/directory/directory-options.service';
import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { NotificationService } from '../../../core/ui/notification.service';
import { AssignShiftDrawerComponent } from './assign-shift-drawer.component';
import { SchedulingService } from './scheduling.service';

describe('AssignShiftDrawerComponent · varios colaboradores', () => {
  const ada: EmployeeOption = { id: 'u-ada', fullName: 'Ada', employeeCode: 'E1' };
  const otto: EmployeeOption = { id: 'u-otto', fullName: 'Otto', employeeCode: 'E2' };

  function setup() {
    const directory = jasmine.createSpyObj<DirectoryOptionsService>('DirectoryOptionsService', [
      'employees',
      'workSites',
      'departments',
    ]);
    directory.employees.and.callFake((_s?: string, _l?: number, dep?: string) => of(dep ? [ada, otto] : [ada]));
    directory.workSites.and.returnValue(of([]));
    directory.departments.and.returnValue(of([{ id: 'd-1', name: 'Ventas' }]));
    const service = jasmine.createSpyObj<SchedulingService>('SchedulingService', ['listShifts', 'listAssignments', 'assignMany']);
    service.listAssignments.and.returnValue(of([]));
    service.assignMany.and.returnValue(of([]));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: DirectoryOptionsService, useValue: directory },
        { provide: SchedulingService, useValue: service },
        { provide: NotificationService, useValue: jasmine.createSpyObj('NotificationService', ['success', 'error']) },
        { provide: MatDialogRef, useValue: jasmine.createSpyObj('MatDialogRef', ['close']) },
        { provide: MAT_DIALOG_DATA, useValue: { schedules: [] } },
      ],
    });
    const component = TestBed.createComponent(AssignShiftDrawerComponent).componentInstance;
    return { component: component as unknown as Record<string, any>, service };
  }

  it('agregar un departamento suma a su personal sin duplicar y guarda en una sola llamada', () => {
    const { component, service } = setup();
    const form = component['form'];
    form.controls.userIds.setValue(['u-ada']);

    component['addDepartment']('d-1');

    expect(form.controls.userIds.value).toEqual(['u-ada', 'u-otto']);
    expect(component['selectedCount']()).toBe(2);

    form.patchValue({ shiftId: 's-1', validFrom: '2027-01-04', weekdays: ['MONDAY'] });
    component['save']();
    expect(service.assignMany).toHaveBeenCalledOnceWith(
      jasmine.objectContaining({ userIds: ['u-ada', 'u-otto'], shiftId: 's-1', weekdays: ['MONDAY'] }),
    );
  });
});
