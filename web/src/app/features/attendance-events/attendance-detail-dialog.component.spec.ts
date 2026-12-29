import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import localeEs from '@angular/common/locales/es';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { translocoTesting } from '../../core/i18n/transloco-testing';
import { AttendanceDetailDialogComponent } from './attendance-detail-dialog.component';
import { AttendanceEvent } from './attendance-events.models';
import { AttendanceEventsService } from './attendance-events.service';

/** Mismo marcado que el QR grande de la geocerca, que comparte el marco `.nx-qr`/`.nx-foto`. */
@Component({
  standalone: true,
  template: `<div class="nx-capa__cuerpo"><div class="nx-qr" style="width: 100%"></div></div>`,
  styles: [':host { display: flex; flex-direction: column; width: 400px; max-height: inherit; }'],
})
class QrDialogComponent {}

/** Karma carga los estilos globales reales, así que aquí se mide el diálogo tal como se pinta. */
describe('AttendanceDetailDialogComponent · foto de evidencia completa', () => {
  // Karma ejecuta las pruebas en un iframe: su alto es el del viewport que ve el diálogo.
  const frame = window.frameElement as HTMLElement | null;
  const frameStyle = frame?.getAttribute('style') ?? null;

  beforeAll(() => registerLocaleData(localeEs));

  afterEach(() => {
    TestBed.inject(MatDialog).closeAll();
    if (frameStyle === null) frame?.removeAttribute('style');
    else frame?.setAttribute('style', frameStyle);
  });

  function photo(width: number, height: number): string {
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    canvas.getContext('2d')!.fillRect(0, 0, width, height);
    return canvas.toDataURL('image/jpeg');
  }

  function setViewport(viewport: { w: number; h: number }): void {
    if (!frame) throw new Error('La prueba necesita el iframe de Karma para fijar el viewport');
    frame.style.width = `${viewport.w}px`;
    frame.style.height = `${viewport.h}px`;
    expect(window.innerHeight).toBe(viewport.h);
  }

  async function open(width: number, height: number, viewport: { w: number; h: number }) {
    setViewport(viewport);

    const service = jasmine.createSpyObj<AttendanceEventsService>('AttendanceEventsService', ['evidenceUrl']);
    service.evidenceUrl.and.returnValue(of({ url: photo(width, height) }));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: AttendanceEventsService, useValue: service },
        provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations(),
      ],
    });
    const data = {
      recordId: 'r1', userId: 'u1', eventType: 'ENTRY', status: 'ACCEPTED', serverTime: '2026-12-10T14:00:00Z',
      employeeName: 'Ana Pérez', employeeCode: 'E-001', workSite: 'Matriz', gpsAccuracyM: 8, distanceToSiteM: 12,
      biometricVerified: true, source: 'ONLINE', hasEvidence: true,
    } as unknown as AttendanceEvent;
    const ref = TestBed.inject(MatDialog).open(AttendanceDetailDialogComponent, { data });
    ref.componentRef!.changeDetectorRef.detectChanges();

    const host = ref.componentRef!.location.nativeElement as HTMLElement;
    const img = host.querySelector<HTMLImageElement>('.nx-foto img')!;
    await img.decode();
    return {
      img,
      box: host.querySelector<HTMLElement>('.nx-foto')!,
      body: host.querySelector<HTMLElement>('.nx-capa__cuerpo')!,
      footer: host.querySelector<HTMLElement>('.nx-capa__pie')!,
    };
  }

  const viewports = [{ w: 1280, h: 800 }, { w: 1280, h: 420 }, { w: 390, h: 700 }];
  const photos = [{ name: 'vertical', w: 1080, h: 1920 }, { name: 'horizontal', w: 1920, h: 1080 }];

  for (const viewport of viewports) {
    for (const p of photos) {
      it(`foto ${p.name} en ${viewport.w}×${viewport.h}: entera, sin deformar y con el pie visible`, async () => {
        const { img, box, body, footer } = await open(p.w, p.h, viewport);
        const image = img.getBoundingClientRect();
        const frameBox = box.getBoundingClientRect();

        // El contenedor no recorta la foto por ningún lado (1 px de tolerancia por redondeo).
        expect(image.height).toBeGreaterThan(100);
        expect(frameBox.top).toBeLessThanOrEqual(image.top + 1);
        expect(frameBox.bottom).toBeGreaterThanOrEqual(image.bottom - 1);
        expect(frameBox.left).toBeLessThanOrEqual(image.left + 1);
        expect(frameBox.right).toBeGreaterThanOrEqual(image.right - 1);
        expect(image.width / image.height).toBeCloseTo(p.w / p.h, 1);

        // Cabe de una vez en el cuerpo, que se desplaza hasta mostrarla completa.
        expect(image.height).toBeLessThanOrEqual(body.clientHeight);
        img.scrollIntoView({ block: 'center' });
        const visible = body.getBoundingClientRect();
        expect(img.getBoundingClientRect().top).toBeGreaterThanOrEqual(visible.top - 1);
        expect(img.getBoundingClientRect().bottom).toBeLessThanOrEqual(visible.bottom + 1);

        // El pie (Cerrar) sigue dentro de la ventana.
        expect(footer.getBoundingClientRect().bottom).toBeLessThanOrEqual(viewport.h);
      });
    }
  }

  it('el marco del QR tampoco se aplasta en una ventana baja', () => {
    setViewport({ w: 1280, h: 320 });
    TestBed.configureTestingModule({ providers: [provideNoopAnimations()] });
    const ref = TestBed.inject(MatDialog).open(QrDialogComponent);
    const qr = (ref.componentRef!.location.nativeElement as HTMLElement).querySelector('.nx-qr')!.getBoundingClientRect();
    expect(qr.width).toBeGreaterThan(300);
    expect(qr.height).toBeCloseTo(qr.width, 0);
  });
});
