import { HttpErrorResponse } from '@angular/common/http';
import { TestBed, fakeAsync, flush, tick, discardPeriodicTasks } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { of, throwError } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { LiveQr } from '../admin/work-sites/geofence/geofence.models';
import { GeofenceService } from '../admin/work-sites/geofence/geofence.service';
import { QrDisplayComponent } from './qr-display.component';

describe('QrDisplayComponent · pantalla del QR rotativo', () => {
  function live(token: string, now: number): LiveQr {
    return {
      token, rotationSeconds: 30, workSiteId: 's1', workSiteName: 'Planta Norte',
      serverTime: new Date(now).toISOString(),
      refreshAt: new Date(now + 10_000).toISOString(),
      expiresAt: new Date(now + 40_000).toISOString(),
    };
  }

  function setup(service: jasmine.SpyObj<GeofenceService>) {
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: GeofenceService, useValue: service },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ key: 'clave' }) } } },
      ],
    });
    const fixture = TestBed.createComponent(QrDisplayComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('muestra el centro y pide el siguiente código cuando cambia la ventana', fakeAsync(() => {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService', ['liveQr']);
    service.liveQr.and.callFake(() => of(live(`t${service.liveQr.calls.count()}`, Date.now())));
    const { fixture, el } = setup(service);

    expect(service.liveQr).toHaveBeenCalledWith('clave');
    expect(el.textContent).toContain('Planta Norte');

    tick(10_500);
    fixture.detectChanges();
    expect(service.liveQr).toHaveBeenCalledTimes(2);

    fixture.destroy();
    discardPeriodicTasks();
    flush();
  }));

  it('con una clave que ya no existe deja de pedir y lo dice', fakeAsync(() => {
    const service = jasmine.createSpyObj<GeofenceService>('GeofenceService', ['liveQr']);
    service.liveQr.and.returnValue(throwError(() => new HttpErrorResponse({ status: 404 })));
    const { fixture, el } = setup(service);
    fixture.detectChanges();

    expect(el.textContent).toContain('Esta pantalla ya no está activa');
    tick(30_000);
    expect(service.liveQr).toHaveBeenCalledTimes(1);

    fixture.destroy();
    discardPeriodicTasks();
  }));
});
