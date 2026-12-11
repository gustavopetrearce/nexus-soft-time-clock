import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { OvertimePolicy } from './overtime.models';
import { OvertimeService } from './overtime.service';
import { OvertimePolicyCardComponent } from './overtime-policy-card.component';

describe('OvertimePolicyCardComponent · reglas de tiempo extra', () => {
  const off: OvertimePolicy = {
    exitToleranceEnabled: false, exitToleranceMin: 30, roundingEnabled: false, roundingBlockMin: 30,
    ignoreEarlyArrival: false, dailyMinimumEnabled: false, dailyMinimumMin: 30, eligibility: 'ALL', eligible: [],
    requiresApproval: false,
  };
  const listed: OvertimePolicy = {
    ...off, exitToleranceEnabled: true, eligibility: 'LISTED',
    eligible: [{ kind: 'USER', refId: 'u1', label: 'Ada Lovelace (E-1)' }],
  };

  function setup(workSiteId: string | null) {
    const service = jasmine.createSpyObj<OvertimeService>('OvertimeService',
      ['company', 'saveCompany', 'site', 'saveSite', 'inherit', 'candidates']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: OvertimeService, useValue: service }, provideNoopAnimations()],
    });
    const create = () => {
      const fixture = TestBed.createComponent(OvertimePolicyCardComponent);
      fixture.componentRef.setInput('workSiteId', workSiteId);
      fixture.detectChanges();
      return { fixture, el: fixture.nativeElement as HTMLElement };
    };
    return { service, create };
  }

  it('empresa: muestra la lista de autorizados y guarda sin etiquetas', () => {
    const { service, create } = setup(null);
    service.company.and.returnValue(of(listed));
    service.saveCompany.and.returnValue(of(listed));
    const { el } = create();

    expect(el.querySelectorAll('[data-testid="overtime-eligible"]').length).toBe(1);
    expect(el.textContent).toContain('Ada Lovelace (E-1)');

    el.querySelector<HTMLButtonElement>('[data-testid="overtime-save"]')!.click();
    expect(service.saveCompany).toHaveBeenCalledWith(jasmine.objectContaining({
      exitToleranceEnabled: true,
      eligibility: 'LISTED',
      eligible: [{ kind: 'USER', refId: 'u1' }],
    }));
  });

  it('centro que hereda: no muestra el formulario hasta personalizar', () => {
    const { service, create } = setup('s1');
    service.site.and.returnValue(of({ inherited: true, policy: off }));
    const { fixture, el } = create();

    expect(el.querySelector('[data-testid="overtime-inherited"]')).not.toBeNull();
    expect(el.querySelector('form')).toBeNull();

    el.querySelector<HTMLButtonElement>('[data-testid="overtime-customize"]')!.click();
    fixture.detectChanges();
    expect(el.querySelector('form')).not.toBeNull();
  });

  it('centro con reglas propias: puede volver a las de la empresa', () => {
    const { service, create } = setup('s1');
    service.site.and.returnValue(of({ inherited: false, policy: listed }));
    service.inherit.and.returnValue(of({ inherited: true, policy: off }));
    const { fixture, el } = create();

    el.querySelector<HTMLButtonElement>('[data-testid="overtime-inherit"]')!.click();
    fixture.detectChanges();

    expect(service.inherit).toHaveBeenCalledWith('s1');
    expect(el.querySelector('[data-testid="overtime-inherited"]')).not.toBeNull();
  });
});
