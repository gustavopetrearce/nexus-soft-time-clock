import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ConfirmDialogComponent } from '../../../core/ui/confirm-dialog.component';
import { openDrawer, routedDrawer } from '../../../core/ui/drawer';
import { EmptyStateComponent } from '../../../core/ui/empty-state.component';
import { LoadingBarComponent } from '../../../core/ui/loading-bar.component';
import { NotificationService } from '../../../core/ui/notification.service';
import { PageHeaderComponent } from '../../../core/ui/page-header.component';
import { localizedProblem } from '../../../core/ui/problem-detail';
import { ScrollDirective } from '../../../core/ui/scroll.directive';
import { Department } from './department.models';
import { DepartmentService } from './department.service';
import { DepartmentDrawerData, DepartmentFormComponent } from './department-form.component';

/**
 * Departamentos (V46): cada uno con sus supervisores y su personal. Solo ellos aprueban las
 * vacaciones y permisos de su personal; admin y RR. HH. aprueban los de todos.
 */
@Component({
  selector: 'app-departments',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoPipe,
    EmptyStateComponent,
    LoadingBarComponent,
    PageHeaderComponent,
    ScrollDirective,
  ],
  styles: [`td { white-space: nowrap; }`],
  template: `
    <app-loading-bar [active]="loading()" />
    <app-page-header [title]="'departments.title' | transloco" [subtitle]="'departments.subtitle' | transloco" />

    @if (error()) {
      <app-empty-state tone="error" [message]="'common.loadError' | transloco" [description]="'common.loadErrorHint' | transloco">
        <button mat-stroked-button type="button" (click)="reload()">{{ 'common.retry' | transloco }}</button>
      </app-empty-state>
    } @else {
      <section class="nx-panel nx-panel--listado">
        <div class="nx-filtros nx-filtros--reporte nx-filtros--simple">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="nx-buscador">
            <mat-icon matPrefix>search</mat-icon>
            <mat-label>{{ 'departments.search' | transloco }}</mat-label>
            <input matInput type="search" [formControl]="searchControl" autocomplete="off" />
          </mat-form-field>
          <div class="nx-filtros__acciones">
            <button mat-flat-button type="button" (click)="router.navigate(['new'], { relativeTo: route })"><mat-icon>add</mat-icon>{{ 'departments.new' | transloco }}</button>
          </div>
        </div>

        @if (!loading() && visible().length === 0) {
          @if (search()) {
            <app-empty-state icon="search" [message]="'common.noResults' | transloco">
              <button mat-button type="button" (click)="searchControl.setValue('')">{{ 'common.clearFilters' | transloco }}</button>
            </app-empty-state>
          } @else {
            <app-empty-state icon="corporate_fare" [message]="'departments.empty' | transloco" [description]="'departments.emptyHint' | transloco" />
          }
        } @else {
          <div class="nx-tabla">
            <div class="nx-tabla__scroll nx-scroll" nxScroll>
              <table>
                <thead>
                  <tr>
                    <th scope="col">{{ 'common.name' | transloco }}</th>
                    <th scope="col">{{ 'departments.supervisors' | transloco }}</th>
                    <th scope="col" class="num">{{ 'departments.members' | transloco }}</th>
                    <th scope="col" class="nx-col-acciones">{{ 'common.actions' | transloco }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (d of visible(); track d.id) {
                    <tr>
                      <td><span class="nx-trunc">{{ d.name }}</span></td>
                      <td><span class="nx-trunc" [attr.title]="d.supervisorNames.join(', ')">{{ d.supervisorNames.join(', ') }}</span></td>
                      <td class="num nx-text-numeric">{{ d.memberCount }}</td>
                      <td class="nx-col-acciones">
                        <span class="nx-acciones-fila">
                          <button mat-stroked-button type="button" (click)="edit(d)"><mat-icon>edit</mat-icon>{{ 'common.edit' | transloco }}</button>
                          <button mat-icon-button type="button" [disabled]="busyId() === d.id" (click)="remove(d)"
                                  [attr.aria-label]="'departments.delete' | transloco: { name: d.name }"><mat-icon>delete</mat-icon></button>
                        </span>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </div>
        }
      </section>
    }
  `,
})
export class DepartmentsComponent {
  private readonly service = inject(DepartmentService);
  protected readonly router = inject(Router);
  protected readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  private readonly notify = inject(NotificationService);

  protected readonly departments = signal<Department[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly busyId = signal<string | null>(null);

  protected readonly searchControl = new FormControl('', { nonNullable: true });
  protected readonly search = signal('');
  // ponytail: filtro en el cliente; un tenant tiene pocas decenas de departamentos. Paginar en el servidor si crecen.
  protected readonly visible = computed(() => {
    const q = this.search().toLowerCase();
    return q
      ? this.departments().filter((d) => d.name.toLowerCase().includes(q) || d.supervisorNames.join(' ').toLowerCase().includes(q))
      : this.departments();
  });

  constructor() {
    this.searchControl.valueChanges.pipe(takeUntilDestroyed()).subscribe((v) => this.search.set(v.trim()));
    this.reload();
    routedDrawer<DepartmentFormComponent, boolean>({
      open: (state) =>
        openDrawer<DepartmentFormComponent, DepartmentDrawerData, boolean>(this.dialog, DepartmentFormComponent, {
          data: { departmentId: state.id },
          ariaLabel: this.transloco.translate(state.mode === 'new' ? 'departments.new' : 'departments.edit'),
        }),
      closed: (saved) => {
        if (saved) this.reload();
      },
    });
  }

  protected reload(): void {
    this.loading.set(true);
    this.error.set(false);
    this.service.list().subscribe({
      next: (list) => {
        this.departments.set(list);
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  protected edit(d: Department): void {
    void this.router.navigate([d.id, 'edit'], { relativeTo: this.route });
  }

  protected remove(d: Department): void {
    this.dialog
      .open(ConfirmDialogComponent, {
        data: {
          title: this.transloco.translate('departments.delete', { name: d.name }),
          message: this.transloco.translate('departments.deleteMessage'),
          confirmText: this.transloco.translate('departments.deleteConfirm'),
          color: 'warn',
        },
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) return;
        this.busyId.set(d.id);
        this.service.delete(d.id).subscribe({
          next: () => {
            this.busyId.set(null);
            this.notify.success(this.transloco.translate('departments.deleted'));
            this.reload();
          },
          error: (err) => {
            this.busyId.set(null);
            this.notify.error(localizedProblem(this.transloco, err, 'departments.deleteError'));
          },
        });
      });
  }
}
