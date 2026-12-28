import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatSelect } from '@angular/material/select';
import { By } from '@angular/platform-browser';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { NotificationService } from '../../../core/ui/notification.service';
import { DepartmentFormComponent } from './department-form.component';
import { Department, DepartmentCandidate } from './department.models';
import { DepartmentService } from './department.service';

const person = (id: string): DepartmentCandidate => ({
  id, fullName: id, employeeCode: null, departmentId: null, departmentName: null, workSiteId: null, workSiteName: null,
});

describe('DepartmentFormComponent · varios supervisores', () => {
  function setup(department: Department | null = null) {
    const service = jasmine.createSpyObj<DepartmentService>('DepartmentService', [
      'supervisorOptions', 'candidates', 'get', 'members', 'create', 'update', 'replaceMembers',
    ]);
    const saved: Department = { id: 'd-1', name: 'Ventas', supervisorIds: [], supervisorNames: [], memberCount: 0 };
    service.supervisorOptions.and.returnValue(of([person('ana'), person('beto')]));
    service.candidates.and.returnValue(of(['ana', 'beto', 'carla'].map(person)));
    service.get.and.returnValue(of(department ?? saved));
    service.members.and.returnValue(of([person('carla')]));
    service.create.and.returnValue(of(saved));
    service.update.and.returnValue(of(saved));
    service.replaceMembers.and.returnValue(of([]));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: DepartmentService, useValue: service },
        { provide: MAT_DIALOG_DATA, useValue: { departmentId: department?.id ?? null } },
        { provide: MatDialogRef, useValue: { close: jasmine.createSpy('close') } },
        { provide: NotificationService, useValue: jasmine.createSpyObj('NotificationService', ['success']) },
        provideNoopAnimations(),
      ],
    });
    const fixture = TestBed.createComponent(DepartmentFormComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const save = () => el.querySelector('form')!.dispatchEvent(new Event('submit'));
    return { fixture, component: fixture.componentInstance, service, el, save };
  }

  it('elige varios en el selector, los quita del personal elegido y envía supervisorIds', () => {
    const { fixture, component, service, save } = setup();
    component['form'].controls.name.setValue(' Ventas ');
    component['memberIds'].set(new Set(['beto', 'carla']));

    const select = fixture.debugElement.query(By.directive(MatSelect)).componentInstance as MatSelect;
    select.open();
    fixture.detectChanges();
    select.options.forEach((o) => o._selectViaInteraction());
    fixture.detectChanges();
    save();

    expect(service.create).toHaveBeenCalledOnceWith({ name: 'Ventas', supervisorIds: ['ana', 'beto'] });
    expect(service.replaceMembers).toHaveBeenCalledOnceWith('d-1', ['carla']);
  });

  it('sin supervisores no guarda y marca el campo como inválido', () => {
    const { fixture, component, service, el, save } = setup();
    component['form'].controls.name.setValue('Ventas');
    save();
    fixture.detectChanges();

    expect(service.create).not.toHaveBeenCalled();
    const select = el.querySelector('mat-select')!;
    expect(select.getAttribute('aria-invalid')).toBe('true');
    expect(select.getAttribute('aria-required')).toBe('true');
  });

  it('al editar conserva a los supervisores vigentes y quita a quien ya no puede aprobar', () => {
    const { service, save } = setup({ id: 'd-1', name: 'Ventas', supervisorIds: ['ana', 'baja'], supervisorNames: ['ana', 'baja'], memberCount: 1 });
    save();
    expect(service.update).toHaveBeenCalledOnceWith('d-1', { name: 'Ventas', supervisorIds: ['ana'] });
    expect(service.replaceMembers).toHaveBeenCalledOnceWith('d-1', ['carla']);
  });
});
