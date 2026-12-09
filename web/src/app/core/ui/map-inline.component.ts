import { AfterViewInit, Component, ElementRef, OnChanges, OnDestroy, SimpleChanges, ViewChild, input, output } from '@angular/core';
import * as L from 'leaflet';
import { cssToken } from './css-token';

export interface MapPosition {
  latitude: number;
  longitude: number;
}

/** Vista inicial cuando aún no hay punto: México completo, no el planisferio. */
export const DEFAULT_MAP_VIEW = { center: [23.6, -102.5] as L.LatLngTuple, zoom: 5 };
/** Acercamiento al marcar o buscar un lugar: se distinguen calles y edificios. */
export const PLACE_ZOOM = 17;

export function validLatLng(lat: number, lng: number): boolean {
  return Number.isFinite(lat) && Number.isFinite(lng) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180;
}

/**
 * «19.7592, -99.9139» (también con `;` o espacio) → posición; null si no es válida o está fuera de
 * rango. El punto es el separador decimal.
 */
export function parseLatLng(text: string): MapPosition | null {
  const parts = text.trim().split(/\s*[,;]\s*|\s+/).filter(Boolean);
  if (parts.length !== 2) return null;
  const [lat, lng] = parts.map(Number);
  return validLatLng(lat, lng) ? { latitude: lat, longitude: lng } : null;
}

/**
 * Mapa Leaflet (OSM) embebido directamente en la página — clic para fijar la ubicación,
 * con círculo de radio de precisión GPS. Usado en el formulario de centro de trabajo en
 * vez de un diálogo modal, para igualar el panel "Ubicación en el mapa" de los mockups.
 */
@Component({
  selector: 'app-map-inline',
  standalone: true,
  template: `<div #mapEl style="height:100%;min-height:220px;border-radius:var(--nx-radius-md);overflow:hidden"></div>`,
})
export class MapInlineComponent implements AfterViewInit, OnChanges, OnDestroy {
  @ViewChild('mapEl') private mapEl!: ElementRef<HTMLDivElement>;

  readonly latitude = input<number | null>(null);
  readonly longitude = input<number | null>(null);
  readonly radiusMeters = input<number>(50);
  readonly positionChange = output<MapPosition>();

  private map?: L.Map;
  private marker?: L.Marker;
  private circle?: L.Circle;
  private ready = false;

  ngAfterViewInit(): void {
    this.map = L.map(this.mapEl.nativeElement);
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '© OpenStreetMap',
      maxZoom: 19,
    }).addTo(this.map);

    const lat = this.latitude();
    const lng = this.longitude();
    if (lat != null && lng != null) {
      this.map.setView([lat, lng], PLACE_ZOOM);
      this.renderPoint(lat, lng);
    } else {
      this.map.setView(DEFAULT_MAP_VIEW.center, DEFAULT_MAP_VIEW.zoom);
    }

    // wrap(): tras arrastrar el mapa hacia otra "copia" del mundo, Leaflet da longitudes fuera de
    // ±180 (p. ej. -459.9) que el servidor rechaza; se normalizan al rango válido.
    this.map.on('click', (e: L.LeafletMouseEvent) => {
      const p = e.latlng.wrap();
      this.positionChange.emit({ latitude: p.lat, longitude: p.lng });
    });
    this.ready = true;
    setTimeout(() => this.map?.invalidateSize(), 0);
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (!this.ready || !this.map) {
      return;
    }
    const lat = this.latitude();
    const lng = this.longitude();
    if (lat != null && lng != null && validLatLng(lat, lng)) {
      this.renderPoint(lat, lng);
      if (changes['latitude']?.isFirstChange() === false || changes['longitude']?.isFirstChange() === false) {
        // Acerca si el mapa está lejos (p. ej. el primer punto o un lugar buscado); si ya está
        // cerca, respeta el zoom que eligió el usuario.
        this.map.setView([lat, lng], Math.max(this.map.getZoom(), PLACE_ZOOM));
      }
    }
  }

  ngOnDestroy(): void {
    this.map?.remove();
  }

  centerOnPoint(): void {
    const lat = this.latitude();
    const lng = this.longitude();
    if (lat != null && lng != null) {
      this.map?.setView([lat, lng], PLACE_ZOOM);
    }
  }

  /** Centro actual del mapa, para priorizar resultados cercanos en el buscador. */
  readonly center = (): MapPosition | null => {
    const c = this.map?.getCenter();
    return c ? { latitude: c.lat, longitude: c.lng } : null;
  };

  private renderPoint(lat: number, lng: number): void {
    const point: L.LatLngExpression = [lat, lng];
    if (!this.marker) {
      this.marker = L.marker(point).addTo(this.map as L.Map);
    } else {
      this.marker.setLatLng(point);
    }
    const radius = this.radiusMeters();
    if (!this.circle) {
      this.circle = L.circle(point, { radius, color: cssToken('color-action-primary'), fillColor: cssToken('color-action-primary'), fillOpacity: 0.12 }).addTo(this.map as L.Map);
    } else {
      this.circle.setLatLng(point);
      this.circle.setRadius(radius);
    }
  }
}
