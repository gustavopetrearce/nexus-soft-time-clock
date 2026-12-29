import { TestBed } from '@angular/core/testing';
import { registerLocaleData } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import localeEs from '@angular/common/locales/es';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';

import { DirectoryOptionsService, EmployeeOption } from '../../../core/directory/directory-options.service';
import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { NotificationService } from '../../../core/ui/notification.service';
import { AssignShiftDrawerComponent } from './assign-shift-drawer.component';
import { Assignment } from './scheduling.models';
import { SchedulingService } from './scheduling.service';

describe('AssignShiftDrawerComponent · varios colaboradores', () => {
  const ada: EmployeeOption = { id: 'u-ada', fullName: 'Ada', employeeCode: 'E1' };
  const otto: EmployeeOption = { id: 'u-otto', fullName: 'Otto', employeeCode: 'E2' };

  beforeAll(() => registerLocaleData(localeEs));

  function setup() {
    const directory = jasmine.createSpyObj<DirectoryOptionsService>('DirectoryOptionsService', [
      'employees',
      'workSites',
      'departments',
    ]);
    directory.employees.and.callFake((_s?: string, _l?: number, dep?: string) => of(dep ? [ada, otto] : [ada]));
    directory.workSites.and.returnValue(of([]));
    directory.departments.and.returnValue(of([{ id: 'd-1', name: 'Ventas' }]));
    const service = jasmine.createSpyObj<SchedulingService>('SchedulingService', ['listShifts', 'listAssignments', 'assignMany', 'updateAssignment', 'deleteAssignment']);
    service.listAssignments.and.returnValue(of([]));
    service.assignMany.and.returnValue(of([]));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideNoopAnimations(),
        { provide: DirectoryOptionsService, useValue: directory },
        { provide: SchedulingService, useValue: service },
        { provide: NotificationService, useValue: jasmine.createSpyObj('NotificationService', ['success', 'error']) },
        { provide: MatDialogRef, useValue: jasmine.createSpyObj('MatDialogRef', ['close']) },
        { provide: MAT_DIALOG_DATA, useValue: { schedules: [] } },
      ],
    });
    const fixture = TestBed.createComponent(AssignShiftDrawerComponent);
    return { fixture, component: fixture.componentInstance as unknown as Record<string, any>, service };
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

  describe('editar y eliminar', () => {
    const abierta: Assignment = { id: 'a-1', userId: 'u-ada', shiftId: 's-1', validFrom: '2027-01-04', weekdays: [], everyWeeks: 1 };

    /** Ada elegida, con su asignación abierta en la lista y el segundo turno ya capturado. */
    function conAsignacion() {
      const ctx = setup();
      ctx.service.listAssignments.and.returnValue(of([abierta]));
      ctx.service.updateAssignment.and.returnValue(of(abierta));
      ctx.service.deleteAssignment.and.returnValue(of(undefined));
      ctx.fixture.detectChanges();
      ctx.component['form'].patchValue({ userIds: ['u-ada'], shiftId: 's-2', validFrom: '2027-02-01' });
      ctx.fixture.detectChanges();
      ctx.service.listAssignments.calls.reset();
      const host: HTMLElement = ctx.fixture.nativeElement;
      const click = (selector: string) => {
        host.querySelector<HTMLButtonElement>(selector)!.click();
        ctx.fixture.detectChanges();
      };
      return { ...ctx, host, click };
    }

    function confirmar(fixture: ReturnType<typeof conAsignacion>['fixture'], respuesta: boolean) {
      return spyOn(fixture.debugElement.injector.get(MatDialog), 'open').and.returnValue({
        afterClosed: () => of(respuesta),
      } as MatDialogRef<unknown>);
    }

    it('editar carga la fila con el colaborador fijo, guarda por PUT y retoma el segundo turno', () => {
      const { fixture, component, service, host, click } = conAsignacion();
      const form = component['form'];

      click('[aria-label^="Editar asignación:"]');
      expect(form.controls.userIds.disabled).toBeTrue();
      expect(form.getRawValue()).toEqual(jasmine.objectContaining({ userIds: ['u-ada'], shiftId: 's-1', validFrom: '2027-01-04', validTo: '' }));
      expect(host.textContent).toContain('Editando:');
      expect(host.querySelector('[aria-label^="Eliminar asignación:"]')).withContext('la lista sigue visible').not.toBeNull();

      form.patchValue({ validTo: '2027-01-31' });
      component['save']();
      fixture.detectChanges();

      expect(service.updateAssignment).toHaveBeenCalledOnceWith(
        'a-1',
        jasmine.objectContaining({ shiftId: 's-1', validFrom: '2027-01-04', validTo: '2027-01-31' }),
      );
      expect(service.assignMany).not.toHaveBeenCalled();
      expect(service.listAssignments).toHaveBeenCalledOnceWith('u-ada');
      expect(TestBed.inject(MatDialogRef).close).not.toHaveBeenCalled();
      expect(component['editing']()).toBeNull();
      expect(form.controls.userIds.enabled).toBeTrue();
      expect(form.getRawValue()).toEqual(jasmine.objectContaining({ userIds: ['u-ada'], shiftId: 's-2', validFrom: '2027-02-01' }));
    });

    it('cancelar la edición no guarda; si el servidor rechaza, se sigue editando y se ve el motivo', () => {
      const { fixture, component, service, host, click } = conAsignacion();
      service.updateAssignment.and.returnValue(
        throwError(() => new HttpErrorResponse({ status: 409, error: { code: 'SHIFT_OVERLAP', detail: 'Se empalma con «Vespertino»' } })),
      );
      click('[aria-label^="Editar asignación:"]');
      component['save']();
      fixture.detectChanges();
      expect(host.textContent).toContain('Se empalma con «Vespertino»');
      expect(component['editing']()).toEqual(abierta);

      click('.nx-capa__pie button');
      expect(component['editing']()).toBeNull();
      expect(component['form'].getRawValue().shiftId).toBe('s-2');
      expect(host.textContent).not.toContain('Se empalma con');
    });

    it('el aviso de empalme queda a la vista aunque el formulario esté desplazado', () => {
      const { fixture, component, service, host, click } = conAsignacion();
      service.updateAssignment.and.returnValue(
        throwError(() => new HttpErrorResponse({ status: 409, error: { code: 'SHIFT_OVERLAP', detail: 'Se empalma con «Vespertino»' } })),
      );
      const body = host.querySelector<HTMLElement>('#asignar-turno')!;
      body.style.cssText = 'display: block; height: 200px; overflow-y: auto';
      click('[aria-label^="Editar asignación:"]');
      body.scrollTop = body.scrollHeight;
      expect(body.scrollTop).toBeGreaterThan(200);

      component['save']();
      fixture.detectChanges();

      const alert = host.querySelector('.nx-aviso--error')!.getBoundingClientRect();
      const view = body.getBoundingClientRect();
      expect(alert.top).toBeGreaterThanOrEqual(view.top - 1);
      expect(alert.top).toBeLessThan(view.bottom);
    });

    it('eliminar avisa de los reportes, y solo al confirmar borra y recarga la lista', () => {
      const { fixture, service, click } = conAsignacion();
      const open = confirmar(fixture, false);
      click('[aria-label^="Eliminar asignación:"]');
      expect((open.calls.mostRecent().args[1]!.data as { message: string }).message).toContain('días pasados');
      expect(service.deleteAssignment).not.toHaveBeenCalled();

      open.and.returnValue({ afterClosed: () => of(true) } as MatDialogRef<unknown>);
      service.listAssignments.and.returnValue(of([]));
      click('[aria-label^="Eliminar asignación:"]');
      expect(service.deleteAssignment).toHaveBeenCalledOnceWith('a-1');
      expect(service.listAssignments).toHaveBeenCalledOnceWith('u-ada');
      expect(fixture.nativeElement.textContent).toContain('aún no tiene turnos asignados');
    });
  });
});
