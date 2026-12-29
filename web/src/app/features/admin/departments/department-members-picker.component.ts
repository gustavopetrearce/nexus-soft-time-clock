import { ScrollingModule } from '@angular/cdk/scrolling';
import { Component, computed, input, model, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoPipe } from '@jsverse/transloco';

import { DepartmentCandidate } from './department.models';

export type MembersFilter = 'all' | 'none' | 'other' | 'selected';

/** Resultado de pegar números de empleado. */
export interface PasteResult {
  added: number;
  already: number;
  notFound: string[];
}

/**
 * Elegir el personal de un departamento cuando son cientos o miles: buscar, filtrar (sin
 * departamento, en otro, solo los elegidos, por centro), marcar de golpe todos los que se ven y
 * pegar una columna de números de empleado desde Excel. La lista se dibuja con scroll virtual.
 */
@Component({
  selector: 'app-department-members-picker',
  standalone: true,
  imports: [
    FormsModule,
    ScrollingModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoPipe,
  ],
  styles: [
    `
      :host { display: flex; flex-direction: column; gap: var(--nx-space-gap-related); }
      .enc { display: flex; align-items: baseline; justify-content: space-between; gap: var(--nx-space-gap-inline); flex-wrap: wrap; }
      .enc h3 { margin: 0; }
      .filtros { display: flex; flex-wrap: wrap; gap: var(--nx-space-gap-inline); align-items: center; }
      .filtros mat-form-field { flex: 1 1 200px; }
      .barra { display: flex; align-items: center; justify-content: space-between; gap: var(--nx-space-gap-inline);
               padding: var(--nx-space-2) var(--nx-space-3); border: 1px solid var(--nx-color-border-default);
               border-radius: var(--nx-radius-md) var(--nx-radius-md) 0 0; background: var(--nx-color-surface-subtle); }
      .barra label { display: flex; align-items: center; gap: var(--nx-space-gap-inline); cursor: pointer; }
      .lista { height: 320px; border: 1px solid var(--nx-color-border-default); border-top: 0;
               border-radius: 0 0 var(--nx-radius-md) var(--nx-radius-md); }
      .fila { display: flex; align-items: center; gap: var(--nx-space-gap-inline); height: 48px;
              padding: 0 var(--nx-space-3); cursor: pointer; border-bottom: 1px solid var(--nx-color-border-default); }
      .fila:hover { background: var(--nx-color-surface-subtle); }
      .fila .txt { display: flex; flex-direction: column; min-width: 0; }
      .fila .txt span { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
      .vacio { height: auto; margin: 0; padding: var(--nx-space-4); text-align: center; }
      input[type='checkbox'] { width: 18px; height: 18px; accent-color: var(--nx-color-action-primary); flex: none; }
      .pegar textarea { font-family: var(--nx-font-family-mono); }
      .mueve { color: var(--nx-color-status-warning-fg); }
    `,
  ],
  template: `
    <div class="enc">
      <h3 class="nx-text-small-strong">{{ 'departments.members' | transloco }}</h3>
      <span class="nx-text-small nx-sec" data-testid="members-count">
        {{ (selected().size === 1 ? 'departments.picker.selectedCountOne' : 'departments.picker.selectedCount') | transloco: { n: selected().size, total: candidates().length } }}
      </span>
    </div>

    <div class="filtros">
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-icon matPrefix>search</mat-icon>
        <mat-label>{{ 'departments.picker.search' | transloco }}</mat-label>
        <input matInput type="search" [ngModel]="search()" (ngModelChange)="search.set($event)" autocomplete="off"
               data-testid="members-search" />
      </mat-form-field>
      @if (sites().length > 0) {
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>{{ 'departments.picker.site' | transloco }}</mat-label>
          <mat-select [ngModel]="siteId()" (ngModelChange)="siteId.set($event)">
            <mat-option [value]="''">{{ 'departments.picker.allSites' | transloco }}</mat-option>
            @for (s of sites(); track s.id) { <mat-option [value]="s.id">{{ s.name }}</mat-option> }
          </mat-select>
        </mat-form-field>
      }
    </div>
    <mat-button-toggle-group [ngModel]="filter()" (ngModelChange)="filter.set($event)" hideSingleSelectionIndicator
                             [attr.aria-label]="'departments.picker.filter' | transloco">
      @for (f of filters; track f) {
        <mat-button-toggle [value]="f" [attr.data-testid]="'members-filter-' + f">{{ 'departments.picker.filters.' + f | transloco }}</mat-button-toggle>
      }
    </mat-button-toggle-group>

    <div class="barra">
      <label>
        <input type="checkbox" [checked]="allVisibleSelected()" [indeterminate]="someVisibleSelected()"
               [disabled]="visible().length === 0" (change)="toggleVisible()" data-testid="members-toggle-visible" />
        <span class="nx-text-small">{{ (visible().length === 1 ? 'departments.picker.selectVisibleOne' : 'departments.picker.selectVisible') | transloco: { n: visible().length } }}</span>
      </label>
      @if (selected().size > 0) {
        <button mat-button type="button" (click)="clear()" data-testid="members-clear">
          {{ 'departments.picker.clear' | transloco }}
        </button>
      }
    </div>
    @if (visible().length === 0) {
      <p class="lista vacio nx-text-small nx-sec">{{ 'departments.picker.noResults' | transloco }}</p>
    } @else {
    <cdk-virtual-scroll-viewport class="lista" itemSize="48" [minBufferPx]="400" [maxBufferPx]="800">
      <div class="fila" *cdkVirtualFor="let c of visible(); trackBy: trackById" (click)="toggle(c.id)"
           data-testid="members-row">
        <input type="checkbox" [checked]="selected().has(c.id)" (click)="$event.stopPropagation()"
               (change)="toggle(c.id)" [attr.aria-label]="c.fullName" />
        <div class="txt">
          <span class="nx-text-small">{{ c.fullName }}@if (c.employeeCode) { · {{ c.employeeCode }} }</span>
          <span class="nx-text-small nx-sec">
            @if (c.departmentId && c.departmentId !== departmentId()) {
              <span [class.mueve]="selected().has(c.id)">{{ (selected().has(c.id) ? 'departments.picker.moves' : 'departments.picker.inOther') | transloco: { name: c.departmentName } }}</span>
            }
            @if (c.workSiteName) { @if (c.departmentId && c.departmentId !== departmentId()) { · } {{ c.workSiteName }} }
          </span>
        </div>
      </div>
    </cdk-virtual-scroll-viewport>
    }

    <div class="pegar">
      @if (!pasteOpen()) {
        <button mat-button type="button" (click)="pasteOpen.set(true)" data-testid="members-paste-open">
          <mat-icon>content_paste</mat-icon> {{ 'departments.picker.pasteOpen' | transloco }}
        </button>
      } @else {
        <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width: 100%">
          <mat-label>{{ 'departments.picker.pasteLabel' | transloco }}</mat-label>
          <textarea matInput rows="4" [ngModel]="pasteText()" (ngModelChange)="pasteText.set($event)"
                    data-testid="members-paste"></textarea>
          <mat-hint>{{ 'departments.picker.pasteHint' | transloco }}</mat-hint>
        </mat-form-field>
        <div class="filtros">
          <button mat-stroked-button type="button" (click)="applyPaste()" [disabled]="!pasteText().trim()"
                  data-testid="members-paste-apply">
            <mat-icon>playlist_add</mat-icon> {{ 'departments.picker.pasteApply' | transloco }}
          </button>
          <button mat-button type="button" (click)="pasteOpen.set(false)">{{ 'common.close' | transloco }}</button>
        </div>
        @if (pasteResult(); as r) {
          <p class="nx-text-small" role="status" data-testid="members-paste-result">
            {{ 'departments.picker.pasteResult' | transloco: { added: r.added, already: r.already } }}
            @if (r.notFound.length) {
              <br /><span class="mueve">{{ 'departments.picker.pasteNotFound' | transloco: { n: r.notFound.length, codes: notFoundPreview(r) } }}</span>
            }
          </p>
        }
      }
    </div>
    <p class="nx-text-small nx-sec">{{ 'departments.membersHint' | transloco }}</p>
  `,
})
export class DepartmentMembersPickerComponent {
  /** Todo el personal activo (GET /departments/candidates). */
  readonly candidates = input.required<DepartmentCandidate[]>();
  /** Departamento que se edita; nulo al crear. */
  readonly departmentId = input<string | null>(null);
  /** Un supervisor no puede estar en el personal que supervisa: no se ofrece. */
  readonly supervisorIds = input<string[]>([]);
  /** Ids elegidos. */
  readonly selected = model<Set<string>>(new Set());

  protected readonly filters: MembersFilter[] = ['all', 'none', 'other', 'selected'];
  protected readonly search = signal('');
  protected readonly filter = signal<MembersFilter>('all');
  protected readonly siteId = signal('');
  protected readonly pasteOpen = signal(false);
  protected readonly pasteText = signal('');
  protected readonly pasteResult = signal<PasteResult | null>(null);

  private readonly offered = computed(() => this.candidates().filter((c) => !this.supervisorIds().includes(c.id)));

  protected readonly sites = computed(() => {
    const seen = new Map<string, string>();
    for (const c of this.candidates()) if (c.workSiteId && c.workSiteName) seen.set(c.workSiteId, c.workSiteName);
    return [...seen].map(([id, name]) => ({ id, name })).sort((a, b) => a.name.localeCompare(b.name));
  });

  protected readonly visible = computed(() => {
    const q = normalize(this.search().trim());
    const f = this.filter();
    const site = this.siteId();
    const dep = this.departmentId();
    const sel = this.selected();
    return this.offered().filter((c) => {
      if (site && c.workSiteId !== site) return false;
      if (f === 'none' && c.departmentId) return false;
      if (f === 'other' && (!c.departmentId || c.departmentId === dep)) return false;
      if (f === 'selected' && !sel.has(c.id)) return false;
      return !q || normalize(c.fullName).includes(q) || normalize(c.employeeCode ?? '').includes(q);
    });
  });

  protected readonly allVisibleSelected = computed(() => {
    const v = this.visible();
    const sel = this.selected();
    return v.length > 0 && v.every((c) => sel.has(c.id));
  });

  protected readonly someVisibleSelected = computed(() => {
    const sel = this.selected();
    return !this.allVisibleSelected() && this.visible().some((c) => sel.has(c.id));
  });

  protected trackById = (_: number, c: DepartmentCandidate) => c.id;

  protected toggle(id: string): void {
    const next = new Set(this.selected());
    if (next.has(id)) next.delete(id);
    else next.add(id);
    this.selected.set(next);
  }

  /** Marca todos los que se ven; si ya estaban todos, los desmarca. */
  protected toggleVisible(): void {
    const next = new Set(this.selected());
    const all = this.allVisibleSelected();
    for (const c of this.visible()) {
      if (all) next.delete(c.id);
      else next.add(c.id);
    }
    this.selected.set(next);
  }

  protected clear(): void {
    this.selected.set(new Set());
  }

  /** Agrega por número de empleado lo pegado (una columna de Excel, o separado por comas). */
  protected applyPaste(): void {
    const byCode = new Map<string, string>();
    for (const c of this.offered()) if (c.employeeCode) byCode.set(c.employeeCode.trim().toLowerCase(), c.id);
    const codes = [...new Set(this.pasteText().split(/[\n\r,;\t]+/).map((s) => s.trim()).filter(Boolean))];
    const next = new Set(this.selected());
    const result: PasteResult = { added: 0, already: 0, notFound: [] };
    for (const code of codes) {
      const id = byCode.get(code.toLowerCase());
      if (!id) result.notFound.push(code);
      else if (next.has(id)) result.already++;
      else {
        next.add(id);
        result.added++;
      }
    }
    this.selected.set(next);
    this.pasteResult.set(result);
    if (result.notFound.length === 0) this.pasteText.set('');
  }

  protected notFoundPreview(r: PasteResult): string {
    return r.notFound.slice(0, 10).join(', ') + (r.notFound.length > 10 ? '…' : '');
  }
}

/** Sin acentos ni mayúsculas: «Ángel» se encuentra buscando «angel». */
function normalize(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
}
