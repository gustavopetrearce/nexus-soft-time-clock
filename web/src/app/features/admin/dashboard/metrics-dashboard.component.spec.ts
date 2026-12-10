import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { AuthStore } from '../../../core/auth/auth.store';
import { translocoTesting } from '../../../core/i18n/transloco-testing';
import { Me } from '../../../core/models/auth.models';
import { DashboardService } from './dashboard.service';
import { MetricsDashboardComponent } from './metrics-dashboard.component';

describe('MetricsDashboardComponent · recuadros que llevan a su sección', () => {
  beforeAll(() => registerLocaleData(localeEs));

  async function setup(permissions: string[]) {
    const service = jasmine.createSpyObj<DashboardService>('DashboardService', ['summary']);
    service.summary.and.returnValue(of({ attendanceTodayAccepted: 5, attendanceTodayRejected: 2, openIncidents: 1, activeUsers: 9, activeWorkSites: 3 }));
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: DashboardService, useValue: service }, provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(AuthStore).setUser({ platformAdmin: false, permissions } as unknown as Me);
    const fixture = TestBed.createComponent(MetricsDashboardComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const tiles = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLAnchorElement>('.nx-kpis a.nx-kpi'));
    return tiles.map((a) => a.getAttribute('href'));
  }

  it('con permisos, cada recuadro enlaza a su sección con el filtro del recuadro', async () => {
    const [accepted, rejected, incidents, users, sites] = await setup(['report:export', 'incident:approve', 'user:manage', 'worksite:manage']);
    expect(accepted).toMatch(/^\/attendance-events\?from=\d{4}-\d{2}-\d{2}&to=\d{4}-\d{2}-\d{2}&status=ACCEPTED$/);
    expect(rejected).toContain('status=REJECTED');
    expect(incidents).toBe('/incidents');
    expect(users).toBe('/users?status=ACTIVE');
    expect(sites).toBe('/work-sites');
  });

  it('sin permiso, el recuadro solo informa (sin enlace)', async () => {
    const hrefs = await setup([]);
    expect(hrefs.length).toBe(4);
    expect(hrefs.every((h) => h === null)).toBeTrue();
  });
});
