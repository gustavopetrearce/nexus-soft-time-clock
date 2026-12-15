import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../../../core/i18n/transloco-testing';
import { BeaconSettings } from './geofence.models';
import { GeofenceService } from './geofence.service';
import { BeaconsCardComponent } from './beacons-card.component';

describe('BeaconsCardComponent · beacons Bluetooth por centro', () => {
  const empty: BeaconSettings = { workSiteId: 's1', required: false, beacons: [] };
  const withOne: BeaconSettings = {
    workSiteId: 's1', required: false,
    beacons: [{ id: 'b1', namespaceId: 'edd1ebeac04e5defa017', instanceId: '0123456789ab', label: 'Entrada' }],
  };

  function setup(initial: BeaconSettings) {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService',
      ['beacons', 'setBeaconsRequired', 'addBeacon', 'removeBeacon']);
    service.beacons.and.returnValue(of(initial));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: GeofenceService, useValue: service }, provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(BeaconsCardComponent);
    fixture.componentRef.setInput('workSiteId', 's1');
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    // La sección viene cerrada; se abre para editar.
    el.querySelector<HTMLButtonElement>('[data-testid="beacons-toggle"]')!.click();
    fixture.detectChanges();
    return { fixture, el, service };
  }

  it('viene cerrada y el encabezado resume la configuración', () => {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService', ['beacons']);
    service.beacons.and.returnValue(of(withOne));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: GeofenceService, useValue: service }, provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(BeaconsCardComponent);
    fixture.componentRef.setInput('workSiteId', 's1');
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const toggle = el.querySelector<HTMLButtonElement>('[data-testid="beacons-toggle"]')!;

    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(el.querySelector('form')).toBeNull();
    expect(el.querySelector('[data-testid="beacons-summary"]')!.textContent).toContain('1 beacon');

    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    expect(el.querySelector('form')).not.toBeNull();
  });

  it('sin beacons no se puede exigir', () => {
    const { el } = setup(empty);
    const toggle = el.querySelector<HTMLButtonElement>('[data-testid="beacon-required"] button')!;
    expect(toggle.disabled).toBeTrue();
    expect(el.querySelectorAll('[data-testid="beacon-row"]').length).toBe(0);
  });

  it('lista los beacons del centro y permite exigirlos', () => {
    const { fixture, el, service } = setup(withOne);
    service.setBeaconsRequired.and.returnValue(of({ ...withOne, required: true }));
    expect(el.querySelectorAll('[data-testid="beacon-row"]').length).toBe(1);
    expect(el.textContent).toContain('Entrada');

    el.querySelector<HTMLButtonElement>('[data-testid="beacon-required"] button')!.click();
    fixture.detectChanges();

    expect(service.setBeaconsRequired).toHaveBeenCalledWith('s1', true);
  });

  it('agrega un beacon con los IDs escritos', () => {
    const { fixture, el, service } = setup(empty);
    service.addBeacon.and.returnValue(of(withOne.beacons[0]));
    service.beacons.and.returnValue(of(withOne));
    const inputs = el.querySelectorAll<HTMLInputElement>('form input');
    inputs[0].value = 'EDD1EBEAC04E5DEFA017';
    inputs[0].dispatchEvent(new Event('input'));
    inputs[1].value = '0123456789AB';
    inputs[1].dispatchEvent(new Event('input'));
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('form button[type="submit"]')!.click();
    fixture.detectChanges();

    expect(service.addBeacon).toHaveBeenCalledWith('s1',
      { namespaceId: 'EDD1EBEAC04E5DEFA017', instanceId: '0123456789AB', label: undefined });
    expect(el.querySelectorAll('[data-testid="beacon-row"]').length).toBe(1);
  });

  it('en borrador (alta de centro) junta los beacons sin llamar al servidor', () => {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService', ['beacons', 'addBeacon', 'setBeaconsRequired']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: GeofenceService, useValue: service }, provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(BeaconsCardComponent);
    fixture.componentRef.setInput('draft', true);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    el.querySelector<HTMLButtonElement>('[data-testid="beacons-toggle"]')!.click();
    fixture.detectChanges();

    const inputs = el.querySelectorAll<HTMLInputElement>('form input');
    inputs[0].value = 'EDD1EBEAC04E5DEFA017';
    inputs[0].dispatchEvent(new Event('input'));
    inputs[1].value = '0123456789AB';
    inputs[1].dispatchEvent(new Event('input'));
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('form button[type="submit"]')!.click();
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('[data-testid="beacon-required"] button')!.click();
    fixture.detectChanges();

    expect(service.beacons).not.toHaveBeenCalled();
    expect(service.addBeacon).not.toHaveBeenCalled();
    expect(el.querySelectorAll('[data-testid="beacon-row"]').length).toBe(1);
    expect(fixture.componentInstance.pendingBeacons())
      .toEqual([{ namespaceId: 'EDD1EBEAC04E5DEFA017', instanceId: '0123456789AB', label: undefined }]);
    expect(fixture.componentInstance.pendingRequired()).toBeTrue();
  });
});

