import { TestBed } from '@angular/core/testing';
import { TranslocoService, TranslocoTestingModule } from '@jsverse/transloco';

import en from '../../../../public/i18n/en.json';
import es from '../../../../public/i18n/es.json';
import { auditActionLabel, auditResourceLabel } from '../audit/audit.labels';
import { humanizeCode, incidentDescription, rejectionLabel, resolutionNote } from './incident.labels';

describe('códigos traducidos', () => {
  let transloco: TranslocoService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [TranslocoTestingModule.forRoot({
        langs: { es, en }, translocoConfig: { availableLangs: ['es', 'en'], defaultLang: 'es' }, preloadLangs: true,
      })],
    });
    transloco = TestBed.inject(TranslocoService);
  });

  it('descripciones de incidencia en español, sin códigos', () => {
    transloco.setActiveLang('es');
    expect(incidentDescription('Registro rechazado: OUT_OF_GEOFENCE')).toBe('Registro rechazado: Fuera de la geocerca');
    expect(incidentDescription('SALIDA fuera de la ventana del turno')).toBe('Hora salida fuera de la ventana del turno');
    expect(incidentDescription('ENTRADA sin turno asignado vigente')).toBe('Hora entrada sin turno asignado vigente');
    expect(incidentDescription('Retardo de 12 min')).toBe('Retardo de 12 min');
    expect(incidentDescription('Texto libre del supervisor')).toBe('Texto libre del supervisor');
  });

  it('descripciones y notas en inglés', () => {
    transloco.setActiveLang('en');
    expect(incidentDescription('Registro rechazado: OUT_OF_GEOFENCE')).not.toContain('OUT_OF_GEOFENCE');
    expect(incidentDescription('Registro rechazado: OUT_OF_GEOFENCE')).toContain('Attendance rejected');
    expect(incidentDescription('Retardo de 12 min')).toBe('12 min late');
    expect(resolutionNote('Marcación cancelada: duplicada')).toBe('Attendance cancelled: duplicada');
  });

  it('códigos desconocidos se muestran legibles', () => {
    transloco.setActiveLang('es');
    expect(rejectionLabel('NUEVO_MOTIVO_X')).toBe('Nuevo motivo x');
    expect(humanizeCode('OUT_OF_GEOFENCE')).toBe('Out of geofence');
  });

  it('bitácora: acciones y recursos traducidos', () => {
    transloco.setActiveLang('es');
    expect(auditActionLabel('UPDATE')).toBe('Modificación');
    expect(auditActionLabel('AttendanceRejected')).toBe('Registro rechazado');
    expect(auditResourceLabel('WorkSiteJpaEntity')).toBe('Centro de trabajo');
    expect(auditResourceLabel('FooBarJpaEntity')).toBe('Foo bar');
  });
});
