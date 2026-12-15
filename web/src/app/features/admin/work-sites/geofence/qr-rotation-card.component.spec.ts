import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../../../core/i18n/transloco-testing';
import { QrPolicy } from './geofence.models';
import { GeofenceService } from './geofence.service';
import { QrRotationCardComponent } from './qr-rotation-card.component';

describe('QrRotationCardComponent · QR rotativo por centro', () => {
  const fixed: QrPolicy = { workSiteId: 's1', mode: 'STATIC', rotationSeconds: null, displayKey: null };
  const rotating: QrPolicy = { workSiteId: 's1', mode: 'ROTATING', rotationSeconds: 30, displayKey: 'clave-123' };

  function setup(initial: QrPolicy) {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService', ['qrPolicy', 'updateQrPolicy', 'regenerateDisplayKey']);
    service.qrPolicy.and.returnValue(of(initial));
    service.updateQrPolicy.and.returnValue(of(rotating));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: GeofenceService, useValue: service }, provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(QrRotationCardComponent);
    fixture.componentRef.setInput('workSiteId', 's1');
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, service };
  }

  it('por defecto el centro usa QR fijo y no muestra enlace de pantalla', () => {
    const { el } = setup(fixed);
    expect(el.querySelector('[data-testid="display-url"]')).toBeNull();
    const save = el.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    expect(save.disabled).toBeTrue();
  });

  it('activar el modo rotativo guarda los segundos elegidos y muestra el enlace', () => {
    const { fixture, el, service } = setup(fixed);
    const toggles = el.querySelectorAll<HTMLButtonElement>('mat-button-toggle button');
    toggles[1].click();
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    fixture.detectChanges();

    expect(service.updateQrPolicy).toHaveBeenCalledWith('s1', 30);
    expect(el.querySelector('[data-testid="display-url"]')!.textContent).toContain('/qr-display/clave-123');
  });

  it('volver a QR fijo envía rotación nula', () => {
    const { fixture, el, service } = setup(rotating);
    service.updateQrPolicy.and.returnValue(of(fixed));
    el.querySelectorAll<HTMLButtonElement>('mat-button-toggle button')[0].click();
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    fixture.detectChanges();

    expect(service.updateQrPolicy).toHaveBeenCalledWith('s1', null);
    expect(el.querySelector('[data-testid="display-url"]')).toBeNull();
  });

  it('en borrador (alta de centro) no consulta ni guarda: entrega lo elegido', () => {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService', ['qrPolicy', 'updateQrPolicy']);
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: GeofenceService, useValue: service }, provideNoopAnimations()],
    });
    const fixture = TestBed.createComponent(QrRotationCardComponent);
    fixture.componentRef.setInput('draft', true);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;

    expect(service.qrPolicy).not.toHaveBeenCalled();
    expect(el.querySelector('button[type="submit"]')).toBeNull();
    expect(fixture.componentInstance.pendingRotationSeconds()).toBeNull();

    el.querySelectorAll<HTMLButtonElement>('mat-button-toggle button')[1].click();
    fixture.detectChanges();
    expect(fixture.componentInstance.pendingRotationSeconds()).toBe(30);
    expect(service.updateQrPolicy).not.toHaveBeenCalled();
  });
});
