import { Component, computed, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';

import { NotificationService } from '../../../core/ui/notification.service';
import { localizedProblem } from '../../../core/ui/problem-detail';
import {
  ELIGIBLE_KINDS,
  EligibleKind,
  OvertimeEligibility,
  OvertimeEligible,
  OvertimePolicy,
  ROUNDING_BLOCKS,
  SiteOvertimePolicy,
} from './overtime.models';
import { OvertimeService } from './overtime.service';

/**
 * Reglas de tiempo extra (V43), de la empresa o de un centro ({@link workSiteId}). Cada regla se
 * enciende por separado y con todas apagadas el extra es el de siempre. Un centro usa las de la
 * empresa hasta que se personaliza, y puede volver a heredarlas.
 */
@Component({
  selector: 'app-overtime-policy-card',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoPipe,
  ],
  styles: [
    `
      h2, p { margin: var(--nx-space-0); }
      form, .rules { display: flex; flex-direction: column; gap: var(--nx-space-gap-related); }
      .rule { display: flex; flex-direction: column; gap: var(--nx-space-1, 4px); }
      .rule mat-form-field { max-width: 220px; }
      .add { display: flex; flex-wrap: wrap; gap: var(--nx-space-gap-inline); align-items: flex-start; }
      .add mat-form-field { flex: 1 1 200px; }
      ul { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--nx-space-1, 4px); }
      li { display: flex; align-items: center; justify-content: space-between; gap: var(--nx-space-gap-inline); }
      .actions { display: flex; flex-wrap: wrap; gap: var(--nx-space-gap-inline); }
    `,
  ],
  template: `
    <section class="nx-panel" [attr.aria-label]="'overtime.title' | transloco">
      <h2 class="nx-text-heading-4">{{ 'overtime.title' | transloco }}</h2>
      <p class="nx-text-small nx-sec">{{ (siteMode() ? 'overtime.siteText' : 'overtime.text') | transloco }}</p>

      @if (loaded()) {
        @if (siteMode() && inherited() && !customizing()) {
          <p class="nx-text-small" data-testid="overtime-inherited">{{ 'overtime.inherited' | transloco }}</p>
          <div class="actions">
            <button mat-stroked-button type="button" (click)="customizing.set(true)" data-testid="overtime-customize">
              <mat-icon>tune</mat-icon>{{ 'overtime.customize' | transloco }}
            </button>
          </div>
        } @else {
          @if (siteMode() && !inherited()) {
            <span class="nx-chip nx-chip--info">{{ 'overtime.ownRules' | transloco }}</span>
          }
          <form [formGroup]="form" (ngSubmit)="save()" novalidate>
            <div class="rules">
              <div class="rule">
                <mat-slide-toggle formControlName="exitToleranceEnabled">{{ 'overtime.exitTolerance' | transloco }}</mat-slide-toggle>
                <span class="nx-text-small nx-sec">{{ 'overtime.exitToleranceText' | transloco }}</span>
                @if (form.controls.exitToleranceEnabled.value) {
                  <mat-form-field appearance="outline">
                    <mat-label>{{ 'overtime.minutes' | transloco }}</mat-label>
                    <input matInput type="number" min="1" max="240" formControlName="exitToleranceMin" />
                  </mat-form-field>
                }
              </div>

              <div class="rule">
                <mat-slide-toggle formControlName="roundingEnabled">{{ 'overtime.rounding' | transloco }}</mat-slide-toggle>
                <span class="nx-text-small nx-sec">{{ 'overtime.roundingText' | transloco }}</span>
                @if (form.controls.roundingEnabled.value) {
                  <mat-form-field appearance="outline">
                    <mat-label>{{ 'overtime.block' | transloco }}</mat-label>
                    <mat-select formControlName="roundingBlockMin">
                      @for (b of blocks; track b) {
                        <mat-option [value]="b">{{ 'overtime.blockOption' | transloco: { n: b } }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                }
              </div>

              <div class="rule">
                <mat-slide-toggle formControlName="ignoreEarlyArrival">{{ 'overtime.earlyArrival' | transloco }}</mat-slide-toggle>
                <span class="nx-text-small nx-sec">{{ 'overtime.earlyArrivalText' | transloco }}</span>
              </div>

              <div class="rule">
                <mat-slide-toggle formControlName="dailyMinimumEnabled">{{ 'overtime.dailyMinimum' | transloco }}</mat-slide-toggle>
                <span class="nx-text-small nx-sec">{{ 'overtime.dailyMinimumText' | transloco }}</span>
                @if (form.controls.dailyMinimumEnabled.value) {
                  <mat-form-field appearance="outline">
                    <mat-label>{{ 'overtime.minutes' | transloco }}</mat-label>
                    <input matInput type="number" min="1" max="480" formControlName="dailyMinimumMin" />
                  </mat-form-field>
                }
              </div>
            </div>

            <div class="rule">
              <mat-slide-toggle formControlName="requiresApproval" data-testid="overtime-approval">{{ 'overtime.requiresApproval' | transloco }}</mat-slide-toggle>
              <span class="nx-text-small nx-sec">{{ 'overtime.requiresApprovalText' | transloco }}</span>
            </div>

            <h3 class="nx-text-small"><strong>{{ 'overtime.who' | transloco }}</strong></h3>
            <mat-button-toggle-group formControlName="eligibility" [attr.aria-label]="'overtime.who' | transloco">
              <mat-button-toggle value="ALL">{{ 'overtime.eligibility.ALL' | transloco }}</mat-button-toggle>
              <mat-button-toggle value="LISTED">{{ 'overtime.eligibility.LISTED' | transloco }}</mat-button-toggle>
              <mat-button-toggle value="NONE">{{ 'overtime.eligibility.NONE' | transloco }}</mat-button-toggle>
            </mat-button-toggle-group>
            <span class="nx-text-small nx-sec">{{ ('overtime.eligibilityText.' + form.controls.eligibility.value) | transloco }}</span>

            @if (form.controls.eligibility.value === 'LISTED') {
              @if (eligible().length) {
                <ul>
                  @for (e of eligible(); track e.kind + e.refId) {
                    <li data-testid="overtime-eligible">
                      <span class="nx-text-small">
                        <span class="nx-chip nx-chip--neutral">{{ ('overtime.kind.' + e.kind) | transloco }}</span>
                        {{ e.label }}
                      </span>
                      <button mat-icon-button type="button" (click)="removeEligible(e)"
                              [attr.aria-label]="'overtime.remove' | transloco">
                        <mat-icon>close</mat-icon>
                      </button>
                    </li>
                  }
                </ul>
              } @else {
                <p class="nx-text-small nx-sec">{{ 'overtime.emptyList' | transloco }}</p>
              }
              <div class="add">
                <mat-form-field appearance="outline">
                  <mat-label>{{ 'overtime.addKind' | transloco }}</mat-label>
                  <mat-select [formControl]="kind">
                    @for (k of kinds; track k) {
                      <mat-option [value]="k">{{ ('overtime.kind.' + k) | transloco }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                <mat-form-field appearance="outline">
                  <mat-label>{{ 'overtime.search' | transloco }}</mat-label>
                  <input matInput [formControl]="search" [matAutocomplete]="auto" autocomplete="off" />
                  <mat-autocomplete #auto="matAutocomplete" (optionSelected)="addEligible($event)">
                    @for (c of candidates(); track c.refId) {
                      <mat-option [value]="c">{{ c.label }}</mat-option>
                    }
                  </mat-autocomplete>
                </mat-form-field>
              </div>
            }

            <div class="actions">
              @if (!draft()) {
                <button mat-flat-button color="primary" type="submit" [disabled]="busy() || form.invalid"
                        data-testid="overtime-save">
                  {{ 'common.save' | transloco }}
                </button>
              }
              @if (siteMode() && inherited()) {
                <button mat-button type="button" (click)="cancelCustomize()">{{ 'common.cancel' | transloco }}</button>
              }
              @if (siteMode() && !inherited()) {
                <button mat-button type="button" [disabled]="busy()" (click)="inherit()" data-testid="overtime-inherit">
                  {{ 'overtime.useCompany' | transloco }}
                </button>
              }
            </div>
          </form>
        }
      }
    </section>
  `,
})
export class OvertimePolicyCardComponent implements OnInit {
  /** Sin centro: reglas de la empresa. */
  readonly workSiteId = input<string | null>(null);
  /**
   * Borrador (alta de centro): parte de las reglas de la empresa, no guarda y el formulario del
   * centro aplica {@link pendingPolicy} al crearlo.
   */
  readonly draft = input(false);
  /** Reglas de un centro (ya creado o en alta): se heredan o se personalizan. */
  protected readonly siteMode = computed(() => !!this.workSiteId() || this.draft());

  private readonly fb = inject(FormBuilder);
  private readonly service = inject(OvertimeService);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly kinds = ELIGIBLE_KINDS;
  protected readonly blocks = ROUNDING_BLOCKS;

  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly inherited = signal(false);
  protected readonly customizing = signal(false);
  protected readonly eligible = signal<OvertimeEligible[]>([]);
  protected readonly candidates = signal<OvertimeEligible[]>([]);

  /** Política recibida, para descartar la personalización de un centro que aún hereda. */
  private last: OvertimePolicy | null = null;

  protected readonly form = this.fb.nonNullable.group({
    exitToleranceEnabled: false,
    exitToleranceMin: this.fb.nonNullable.control(30, [Validators.required, Validators.min(1), Validators.max(240)]),
    roundingEnabled: false,
    roundingBlockMin: 30,
    ignoreEarlyArrival: false,
    dailyMinimumEnabled: false,
    dailyMinimumMin: this.fb.nonNullable.control(30, [Validators.required, Validators.min(1), Validators.max(480)]),
    eligibility: this.fb.nonNullable.control<OvertimeEligibility>('ALL'),
    requiresApproval: false,
  });

  protected readonly kind = new FormControl<EligibleKind>('USER', { nonNullable: true });
  protected readonly search = new FormControl<string | OvertimeEligible>('', { nonNullable: true });

  ngOnInit(): void {
    this.search.valueChanges
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap((q) => (typeof q === 'string' ? this.service.candidates(this.kind.value, q) : of([]))),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({ next: (c) => this.candidates.set(c), error: () => this.candidates.set([]) });
    this.kind.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.candidates.set([]);
      this.search.setValue('');
    });
    this.load();
  }

  protected addEligible(event: MatAutocompleteSelectedEvent): void {
    const c = event.option.value as OvertimeEligible;
    if (!this.eligible().some((e) => e.kind === c.kind && e.refId === c.refId)) {
      this.eligible.update((list) => [...list, c]);
    }
    this.search.setValue('');
    this.candidates.set([]);
  }

  protected removeEligible(e: OvertimeEligible): void {
    this.eligible.update((list) => list.filter((x) => !(x.kind === e.kind && x.refId === e.refId)));
  }

  protected cancelCustomize(): void {
    if (this.last) this.apply(this.last);
    this.customizing.set(false);
  }

  /** Reglas propias elegidas en borrador; nulo = hereda las de la empresa. */
  pendingPolicy(): OvertimePolicy | null {
    if (!this.customizing() || this.form.invalid) return null;
    return { ...this.form.getRawValue(), eligible: this.eligible().map(({ kind, refId }) => ({ kind, refId })) };
  }

  /** En borrador, ¿personalizó con valores inválidos? */
  invalidDraft(): boolean {
    return this.customizing() && this.form.invalid;
  }

  protected save(): void {
    if (this.draft()) return;
    if (this.form.invalid) return;
    const policy: OvertimePolicy = {
      ...this.form.getRawValue(),
      eligible: this.eligible().map(({ kind, refId }) => ({ kind, refId })),
    };
    this.busy.set(true);
    const siteId = this.workSiteId();
    const done = (p: OvertimePolicy, inherited = false) => {
      this.busy.set(false);
      this.inherited.set(inherited);
      this.customizing.set(false);
      this.apply(p);
      this.notify.success(this.transloco.translate('overtime.saved'));
    };
    const fail = (e: unknown) => {
      this.busy.set(false);
      this.notify.error(localizedProblem(this.transloco, e, 'overtime.saveError'));
    };
    if (siteId) {
      this.service.saveSite(siteId, policy).subscribe({ next: (s) => done(s.policy, s.inherited), error: fail });
    } else {
      this.service.saveCompany(policy).subscribe({ next: (p) => done(p), error: fail });
    }
  }

  protected inherit(): void {
    const siteId = this.workSiteId();
    if (!siteId) return;
    this.busy.set(true);
    this.service.inherit(siteId).subscribe({
      next: (s) => {
        this.busy.set(false);
        this.applySite(s);
        this.notify.success(this.transloco.translate('overtime.inheritedNow'));
      },
      error: (e) => {
        this.busy.set(false);
        this.notify.error(localizedProblem(this.transloco, e, 'overtime.saveError'));
      },
    });
  }

  private load(): void {
    const siteId = this.workSiteId();
    const fail = (e: unknown) => this.notify.error(localizedProblem(this.transloco, e, 'overtime.loadError'));
    if (siteId) {
      this.service.site(siteId).subscribe({ next: (s) => this.applySite(s), error: fail });
    } else if (this.draft()) {
      this.service.company().subscribe({ next: (p) => this.applySite({ policy: p, inherited: true } as SiteOvertimePolicy), error: fail });
    } else {
      this.service.company().subscribe({ next: (p) => this.apply(p), error: fail });
    }
  }

  private applySite(s: SiteOvertimePolicy): void {
    this.inherited.set(s.inherited);
    this.customizing.set(false);
    this.apply(s.policy);
  }

  private apply(p: OvertimePolicy): void {
    this.last = p;
    this.form.reset({
      exitToleranceEnabled: p.exitToleranceEnabled,
      exitToleranceMin: p.exitToleranceMin,
      roundingEnabled: p.roundingEnabled,
      roundingBlockMin: p.roundingBlockMin,
      ignoreEarlyArrival: p.ignoreEarlyArrival,
      dailyMinimumEnabled: p.dailyMinimumEnabled,
      dailyMinimumMin: p.dailyMinimumMin,
      eligibility: p.eligibility,
      requiresApproval: p.requiresApproval ?? false,
    });
    this.eligible.set(p.eligible ?? []);
    this.loaded.set(true);
  }
}
