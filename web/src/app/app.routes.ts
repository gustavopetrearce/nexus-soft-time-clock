import { Routes } from '@angular/router';

import { authGuard } from './core/guards/auth.guard';
import { requirePermission } from './core/guards/permission.guard';
import { drawerChildRoutes } from './core/ui/drawer-routes';

/**
 * Enrutado con lazy loading + standalone components (Angular Style Guide).
 * - /login: página pública sin shell.
 * - '' : shell autenticado (MainLayout) que envuelve las páginas privadas (rutas hijas),
 *        protegido por authGuard; cada ruta añade su guard de permiso (RBAC).
 */
export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./features/auth/login.component').then((m) => m.LoginComponent),
  },
  // Pantalla pública del QR rotativo de una sede (V41): la abre una tablet o TV sin iniciar sesión.
  {
    path: 'qr-display/:key',
    loadComponent: () => import('./features/qr-display/qr-display.component').then((m) => m.QrDisplayComponent),
  },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./layout/main-layout.component').then((m) => m.MainLayoutComponent),
    children: [
      {
        path: 'dashboard',
        loadComponent: () =>
          import('./features/admin/dashboard/metrics-dashboard.component').then(
            (m) => m.MetricsDashboardComponent,
          ),
      },
      {
        path: 'map',
        canActivate: [requirePermission('dashboard:read')],
        loadComponent: () =>
          import('./features/realtime-map/realtime-map.component').then((m) => m.RealtimeMapComponent),
      },
      {
        path: 'incidents',
        canActivate: [requirePermission('incident:approve')],
        loadComponent: () => import('./features/incidents/incidents.component').then((m) => m.IncidentsComponent),
      },
      {
        path: 'overtime-approvals',
        canActivate: [requirePermission('overtime:approve')],
        loadComponent: () =>
          import('./features/overtime-approvals/overtime-approvals.component').then((m) => m.OvertimeApprovalsComponent),
      },
      {
        path: 'reports',
        canActivate: [requirePermission('report:export')],
        loadComponent: () => import('./features/reports/reports.component').then((m) => m.ReportsComponent),
      },
      {
        path: 'attendance-events',
        canActivate: [requirePermission('report:export')],
        loadComponent: () =>
          import('./features/attendance-events/attendance-events.component').then((m) => m.AttendanceEventsComponent),
      },
      {
        path: 'reports/attendance-records',
        canActivate: [requirePermission('report:export')],
        loadComponent: () =>
          import('./features/reports/attendance-records/attendance-records.component').then(
            (m) => m.AttendanceRecordsComponent,
          ),
      },
      {
        path: 'audit',
        canActivate: [requirePermission('audit:read')],
        loadComponent: () => import('./features/audit/audit.component').then((m) => m.AuditComponent),
      },
      {
        path: 'notifications',
        loadComponent: () =>
          import('./features/notifications/notifications.component').then((m) => m.NotificationsComponent),
      },
      {
        path: 'companies',
        canActivate: [requirePermission('company:manage')],
        loadComponent: () =>
          import('./features/admin/companies/companies.component').then((m) => m.CompaniesComponent),
        // Alta y edición en drawer sobre el catálogo; /new y /:id/edit se conservan como su estado.
        children: drawerChildRoutes(),
      },
      {
        path: 'users',
        canActivate: [requirePermission('user:manage')],
        loadComponent: () => import('./features/admin/users/users.component').then((m) => m.UsersComponent),
      },
      {
        path: 'people',
        canActivate: [requirePermission('user:manage')],
        loadComponent: () => import('./features/people/people.component').then((m) => m.PeopleComponent),
      },
      {
        path: 'work-sites',
        canActivate: [requirePermission('worksite:manage')],
        loadComponent: () =>
          import('./features/admin/work-sites/work-sites.component').then((m) => m.WorkSitesComponent),
      },
      {
        path: 'work-sites/new',
        canActivate: [requirePermission('worksite:manage')],
        loadComponent: () =>
          import('./features/admin/work-sites/work-site-form.component').then((m) => m.WorkSiteFormComponent),
      },
      {
        path: 'work-sites/:id/edit',
        canActivate: [requirePermission('worksite:manage')],
        loadComponent: () =>
          import('./features/admin/work-sites/work-site-form.component').then((m) => m.WorkSiteFormComponent),
      },
      {
        path: 'work-sites/:id/geofence',
        canActivate: [requirePermission('geofence:manage')],
        loadComponent: () =>
          import('./features/admin/work-sites/geofence/geofence.component').then((m) => m.GeofenceComponent),
      },
      {
        path: 'integrations',
        canActivate: [requirePermission('integration:manage')],
        loadComponent: () =>
          import('./features/admin/integrations/api-clients.component').then((m) => m.ApiClientsComponent),
      },
      {
        path: 'time-clocks',
        canActivate: [requirePermission('integration:manage')],
        loadComponent: () =>
          import('./features/admin/integrations/time-clocks.component').then((m) => m.TimeClocksComponent),
      },
      {
        path: 'projects',
        canActivate: [requirePermission('project:manage')],
        loadComponent: () => import('./features/admin/projects/projects.component').then((m) => m.ProjectsComponent),
        // Alta y edición en drawer sobre el catálogo; /new y /:id/edit se conservan como su estado.
        children: drawerChildRoutes(),
      },
      {
        path: 'departments',
        canActivate: [requirePermission('department:manage')],
        loadComponent: () =>
          import('./features/admin/departments/departments.component').then((m) => m.DepartmentsComponent),
        // Alta y edición en drawer sobre el catálogo; /new y /:id/edit se conservan como su estado.
        children: drawerChildRoutes(),
      },
      {
        path: 'scheduling',
        canActivate: [requirePermission('schedule:manage')],
        loadComponent: () =>
          import('./features/admin/scheduling/scheduling.component').then((m) => m.SchedulingComponent),
        // Alta y edición en drawer sobre el catálogo; /new y /:id/edit se conservan como su estado.
        children: drawerChildRoutes(),
      },
      {
        path: 'event-types',
        canActivate: [requirePermission('schedule:manage')],
        loadComponent: () =>
          import('./features/admin/event-types/event-types.component').then((m) => m.EventTypesComponent),
      },
      {
        path: 'vacations',
        canActivate: [requirePermission('vacation:approve')],
        loadComponent: () => import('./features/vacations/vacations.component').then((m) => m.VacationsComponent),
      },
      {
        path: 'permits',
        canActivate: [requirePermission('permit:manage')],
        loadComponent: () => import('./features/permits/permits.component').then((m) => m.PermitsComponent),
      },
      {
        path: 'permits/incapacities',
        canActivate: [requirePermission('permit:manage')],
        loadComponent: () =>
          import('./features/permits/incapacities.component').then((m) => m.IncapacitiesComponent),
      },
      {
        path: 'sanctions',
        canActivate: [requirePermission('sanction:manage')],
        loadComponent: () => import('./features/sanctions/sanctions.component').then((m) => m.SanctionsComponent),
      },
      {
        path: 'contracts',
        canActivate: [requirePermission('contract:manage')],
        loadComponent: () => import('./features/contracts/contracts.component').then((m) => m.ContractsComponent),
      },
      {
        path: 'settings',
        canActivate: [requirePermission('vacation:manage')],
        loadComponent: () =>
          import('./features/admin/settings/settings.component').then((m) => m.SettingsComponent),
      },
      {
        path: 'forbidden',
        loadComponent: () => import('./features/support/forbidden.component').then((m) => m.ForbiddenComponent),
      },
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
    ],
  },
  { path: '**', redirectTo: '' },
];
