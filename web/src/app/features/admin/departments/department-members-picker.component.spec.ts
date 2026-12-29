import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';

import { DepartmentMembersPickerComponent } from './department-members-picker.component';
import { DepartmentCandidate } from './department.models';

function person(i: number, extra: Partial<DepartmentCandidate> = {}): DepartmentCandidate {
  return {
    id: `u-${i}`,
    fullName: `Persona ${i}`,
    employeeCode: `E-${i}`,
    departmentId: null,
    departmentName: null,
    workSiteId: null,
    workSiteName: null,
    ...extra,
  };
}

describe('DepartmentMembersPickerComponent', () => {
  let fixture: ComponentFixture<DepartmentMembersPickerComponent>;
  let component: DepartmentMembersPickerComponent;
  // 1 000 personas: la mitad ya en «Ventas»; la 7 es el supervisor.
  const people = Array.from({ length: 1000 }, (_, i) =>
    person(i, i % 2 === 0 ? { departmentId: 'd-ventas', departmentName: 'Ventas' } : {}),
  );
  people[3] = person(3, { fullName: 'Ángel Rez' });

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DepartmentMembersPickerComponent, TranslocoTestingModule.forRoot({
          langs: { es: { departments: { picker: { selectVisible: 'Elegir los {{n}} que se ven', selectVisibleOne: 'Elegir al único que se ve' } } } },
          translocoConfig: { availableLangs: ['es'], defaultLang: 'es' },
          preloadLangs: true,
        })],
      providers: [provideNoopAnimations()],
    });
    fixture = TestBed.createComponent(DepartmentMembersPickerComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('candidates', people);
    fixture.componentRef.setInput('departmentId', 'd-nuevo');
    fixture.componentRef.setInput('supervisorIds', ['u-7']);
    fixture.detectChanges();
  });

  it('elige de golpe a todos los que se ven con el filtro, sin el supervisor', () => {
    component['filter'].set('none');
    component['toggleVisible']();

    const selected = component.selected();
    expect(selected.size).toBe(499); // 500 sin departamento menos el supervisor
    expect(selected.has('u-7')).toBeFalse();
    expect(selected.has('u-0')).toBeFalse();

    component['toggleVisible']();
    expect(component.selected().size).toBe(0);
  });

  it('busca sin acentos ni mayúsculas, por nombre o número', () => {
    component['search'].set('angel');
    expect(component['visible']().map((c) => c.id)).toEqual(['u-3']);
    component['search'].set('e-999');
    expect(component['visible']().map((c) => c.id)).toEqual(['u-999']);
  });

  it('agrega lo pegado desde Excel y avisa lo que no encontró', () => {
    component.selected.set(new Set(['u-1']));
    component['pasteText'].set('E-1\nE-2\r\nE-3, E-7;NO-EXISTE\t e-4 ');
    component['applyPaste']();

    expect([...component.selected()].sort()).toEqual(['u-1', 'u-2', 'u-3', 'u-4']);
    expect(component['pasteResult']()).toEqual({ added: 3, already: 1, notFound: ['E-7', 'NO-EXISTE'] });
  });

  it('con un solo resultado no dice «los 1»', () => {
    const label = () => fixture.nativeElement.querySelector('.barra label').textContent.trim();
    component['search'].set('angel');
    fixture.detectChanges();
    expect(label()).toBe('Elegir al único que se ve');
    component['search'].set('Persona 1');
    fixture.detectChanges();
    expect(label()).toMatch(/^Elegir los \d+ que se ven$/);
  });

  it('el filtro «Elegidos» muestra solo la selección', () => {
    component.selected.set(new Set(['u-10', 'u-11']));
    component['filter'].set('selected');
    expect(component['visible']().length).toBe(2);
  });
});
