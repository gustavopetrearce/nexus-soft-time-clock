import { Component, DestroyRef, OnInit, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoPipe } from '@jsverse/transloco';
import { debounceTime, distinctUntilChanged } from 'rxjs';

/** Lugar elegido en el buscador: texto para mostrar y coordenadas. */
export interface AddressResult {
  label: string;
  latitude: number;
  longitude: number;
}

/**
 * Búsqueda de lugares (datos de OpenStreetMap). Las sugerencias mientras se escribe van a Photon, que
 * admite autocompletado. Nominatim lo prohíbe, así que solo se usa con Enter o si Photon no responde,
 * una búsqueda a la vez.
 */
export const GEOCODER_URL = 'https://photon.komoot.io/api/';
export const FALLBACK_GEOCODER_URL = 'https://nominatim.openstreetmap.org/search';
const PHOTON_TIMEOUT_MS = 5000;
/**
 * Photon no respondió en esta sesión (caído o bloqueado por la red). Entonces ya no se sugiere al
 * escribir —sería autocompletar contra Nominatim— y se busca solo con Enter.
 */
let photonDown = false;
const MIN_CHARS = 3;
const DEBOUNCE_MS = 400;

interface PhotonFeature {
  geometry: { coordinates: [number, number] };
  properties: Record<string, string | undefined>;
}

/** Texto legible de un resultado de Photon: «Calle 12, Colonia, Ciudad, Estado, País». */
export function photonLabel(p: Record<string, string | undefined>): string {
  const street = p['street'] ? [p['street'], p['housenumber']].filter(Boolean).join(' ') : undefined;
  const parts = [p['name'] !== p['street'] ? p['name'] : undefined, street, p['district'] ?? p['locality'],
    p['city'] ?? p['county'], p['state'], p['country']];
  return parts.filter((x, i) => !!x && parts.indexOf(x) === i).join(', ');
}

/** Convierte la respuesta de Nominatim (`format=jsonv2`) en resultados. */
export function parseNominatim(body: unknown): AddressResult[] {
  if (!Array.isArray(body)) return [];
  return body
    .map((r: { display_name?: string; lat?: string; lon?: string }) => ({
      label: r.display_name ?? '', latitude: Number(r.lat), longitude: Number(r.lon),
    }))
    .filter((r) => r.label.length > 0 && Number.isFinite(r.latitude) && Number.isFinite(r.longitude));
}

/** Convierte la respuesta GeoJSON de Photon en resultados. */
export function parsePhoton(body: { features?: PhotonFeature[] }): AddressResult[] {
  return (body.features ?? [])
    .filter((f) => Array.isArray(f.geometry?.coordinates))
    .map((f) => ({ label: photonLabel(f.properties ?? {}), longitude: f.geometry.coordinates[0], latitude: f.geometry.coordinates[1] }))
    .filter((r) => r.label.length > 0);
}

/**
 * Campo de dirección con sugerencias mientras se escribe. Al elegir una, emite el lugar para que el
 * mapa se acerque y marque el punto. Puede usar el control de un formulario (p. ej. «Dirección» del
 * centro de trabajo) o uno propio (buscador sobre un mapa).
 *
 * La consulta va con `fetch` y no con HttpClient a propósito: así nunca lleva el token del portal
 * (el interceptor de autenticación lo añade a las peticiones de HttpClient).
 */
@Component({
  selector: 'app-address-search',
  standalone: true,
  imports: [ReactiveFormsModule, MatAutocompleteModule, MatFormFieldModule, MatIconModule, MatInputModule, TranslocoPipe],
  styles: [':host { display: block; } mat-form-field { width: 100%; }'],
  template: `
    <mat-form-field appearance="outline" subscriptSizing="dynamic">
      <mat-label>{{ label() || ('map.search.label' | transloco) }}</mat-label>
      <mat-icon matPrefix aria-hidden="true">search</mat-icon>
      <input matInput [formControl]="ctrl" [matAutocomplete]="auto" autocomplete="off" (keydown.enter)="searchNow($event)"
             [placeholder]="'map.search.placeholder' | transloco" />
      @if (searching()) { <mat-hint>{{ 'map.search.searching' | transloco }}</mat-hint> }
      @else if (noResults()) { <mat-hint>{{ 'map.search.noResults' | transloco }}</mat-hint> }
      @else if (enterOnly()) { <mat-hint>{{ 'map.search.hintEnter' | transloco }}</mat-hint> }
      @else { <mat-hint>{{ 'map.search.hint' | transloco }}</mat-hint> }
      <mat-autocomplete #auto="matAutocomplete" (optionSelected)="pick($event)">
        @for (r of results(); track $index) {
          <mat-option [value]="r.label" [attr.data-index]="$index">
            <mat-icon aria-hidden="true">place</mat-icon>{{ r.label }}
          </mat-option>
        }
      </mat-autocomplete>
    </mat-form-field>
  `,
})
export class AddressSearchComponent implements OnInit {
  private readonly destroyRef = inject(DestroyRef);

  /** Control del formulario donde se escribe; si no se pasa, el componente usa uno propio. */
  readonly control = input<FormControl<string> | null>(null);
  readonly label = input<string>('');
  /**
   * Punto para priorizar resultados cercanos (p. ej. el centro actual del mapa). Es una función que
   * se consulta al buscar: un objeto nuevo en cada detección de cambios rompería el modo desarrollo.
   */
  readonly near = input<(() => { latitude: number; longitude: number } | null) | null>(null);
  readonly selected = output<AddressResult>();

  protected ctrl: FormControl<string> = new FormControl('', { nonNullable: true });
  protected readonly results = signal<AddressResult[]>([]);
  protected readonly searching = signal(false);
  protected readonly noResults = signal(false);
  protected readonly enterOnly = signal(photonDown);
  private readonly trigger = viewChild(MatAutocompleteTrigger);
  private request?: AbortController;
  private pickedLabel: string | null = null;
  private explicitQuery: string | null = null;

  ngOnInit(): void {
    this.ctrl = this.control() ?? this.ctrl;
    this.ctrl.valueChanges
      .pipe(debounceTime(DEBOUNCE_MS), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef))
      .subscribe((text) => void this.search(text));
  }

  /** Enter: búsqueda inmediata con el buscador de respaldo (útil si las sugerencias no llegan). */
  protected searchNow(event: Event): void {
    if (this.results().length) return; // Enter elige la sugerencia resaltada
    event.preventDefault();
    this.explicitQuery = this.ctrl.value.trim();
    void this.search(this.ctrl.value, true);
  }

  private async search(text: string, explicit = false): Promise<void> {
    const q = text.trim();
    // La búsqueda de sugerencias que llega tras un Enter es del mismo texto: no la cancela.
    if (!explicit && q === this.explicitQuery) return;
    this.request?.abort();
    this.noResults.set(false);
    // Al elegir una opción el control cambia a su texto: no se vuelve a buscar lo mismo.
    if (q.length < MIN_CHARS || (!explicit && (q === this.pickedLabel || photonDown))) {
      this.results.set([]);
      this.searching.set(false);
      return;
    }
    const controller = new AbortController();
    this.request = controller;
    this.searching.set(true);
    try {
      let found = explicit ? null : await this.photon(q, controller);
      if (found === null && !explicit && !controller.signal.aborted) {
        photonDown = true;
        this.enterOnly.set(true);
      }
      if (found === null && !controller.signal.aborted) found = await this.nominatim(q, controller);
      if (controller.signal.aborted) return;
      this.results.set(found ?? []);
      this.noResults.set(!found?.length);
      // Con Enter no hubo tecleo que abriera la lista: se abre al llegar los resultados.
      if (found?.length) setTimeout(() => this.trigger()?.openPanel());
    } finally {
      if (this.request === controller) this.searching.set(false);
    }
  }

  /** Sugerencias de Photon; null si no respondió (caído, bloqueado o lento) para usar el respaldo. */
  private async photon(q: string, controller: AbortController): Promise<AddressResult[] | null> {
    const url = new URL(GEOCODER_URL);
    url.searchParams.set('q', q);
    url.searchParams.set('limit', '6');
    const near = this.near()?.() ?? null;
    if (near) {
      url.searchParams.set('lat', String(near.latitude));
      url.searchParams.set('lon', String(near.longitude));
    }
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      const res = await Promise.race([
        fetch(url, { signal: controller.signal, credentials: 'omit', referrerPolicy: 'no-referrer' }),
        new Promise<null>((resolve) => (timer = setTimeout(() => resolve(null), PHOTON_TIMEOUT_MS))),
      ]);
      return res && res.ok ? parsePhoton(await res.json()) : null;
    } catch {
      return null;
    } finally {
      clearTimeout(timer);
    }
  }

  /** Una búsqueda en Nominatim (resultados en español). */
  private async nominatim(q: string, controller: AbortController): Promise<AddressResult[]> {
    const url = new URL(FALLBACK_GEOCODER_URL);
    url.searchParams.set('q', q);
    url.searchParams.set('format', 'jsonv2');
    url.searchParams.set('limit', '6');
    url.searchParams.set('accept-language', 'es');
    try {
      const res = await fetch(url, { signal: controller.signal, credentials: 'omit' });
      return res.ok ? parseNominatim(await res.json()) : [];
    } catch {
      return [];
    }
  }

  protected pick(event: MatAutocompleteSelectedEvent): void {
    const index = Number(event.option._getHostElement().getAttribute('data-index'));
    const result = this.results()[index];
    if (!result) return;
    this.pickedLabel = result.label;
    this.results.set([]);
    this.selected.emit(result);
  }
}
