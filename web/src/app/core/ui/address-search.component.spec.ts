import { parsePhoton, photonLabel } from './address-search.component';

describe('address-search (Photon)', () => {
  it('arma una etiqueta legible sin repetir partes', () => {
    expect(photonLabel({ name: 'Avenida Reforma', street: 'Avenida Reforma', housenumber: '222', city: 'Ciudad de México',
      state: 'Ciudad de México', country: 'México' })).toBe('Avenida Reforma 222, Ciudad de México, México');
    expect(photonLabel({ name: 'San Miguel Tenochtitlan', state: 'Estado de México', country: 'México' }))
      .toBe('San Miguel Tenochtitlan, Estado de México, México');
  });

  it('convierte GeoJSON [lon, lat] a latitud y longitud', () => {
    const r = parsePhoton({ features: [
      { geometry: { coordinates: [-99.16, 19.43] }, properties: { name: 'Oficinas', city: 'CDMX', country: 'México' } },
      { geometry: { coordinates: [1, 2] }, properties: {} },
    ] });
    expect(r).toEqual([{ label: 'Oficinas, CDMX, México', latitude: 19.43, longitude: -99.16 }]);
  });

  it('respuesta vacía: sin resultados', () => {
    expect(parsePhoton({})).toEqual([]);
  });
});

describe('address-search (Nominatim)', () => {
  it('convierte la respuesta jsonv2', async () => {
    const { parseNominatim } = await import('./address-search.component');
    expect(parseNominatim([{ display_name: 'San Miguel Tenochtitlan, Jocotitlán, México', lat: '19.7588', lon: '-99.9203' }]))
      .toEqual([{ label: 'San Miguel Tenochtitlan, Jocotitlán, México', latitude: 19.7588, longitude: -99.9203 }]);
    expect(parseNominatim({ error: 'x' })).toEqual([]);
  });
});

describe('AddressSearchComponent', () => {
  const nominatimBody = [{ display_name: 'San Miguel Tenochtitlan, Jocotitlán, México', lat: '19.7588', lon: '-99.9203' }];

  async function setup(fetchImpl: (url: string) => Promise<Response>) {
    const { TestBed } = await import('@angular/core/testing');
    const { TranslocoTestingModule } = await import('@jsverse/transloco');
    const { provideNoopAnimations } = await import('@angular/platform-browser/animations');
    const { AddressSearchComponent } = await import('./address-search.component');
    spyOn(window, 'fetch').and.callFake(((input: RequestInfo | URL) => fetchImpl(String(input))) as typeof fetch);
    await TestBed.configureTestingModule({
      imports: [AddressSearchComponent, TranslocoTestingModule.forRoot({ langs: { es: {} }, translocoConfig: { availableLangs: ['es'], defaultLang: 'es' } })],
      providers: [provideNoopAnimations()],
    }).compileComponents();
    const fixture = TestBed.createComponent(AddressSearchComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('con Enter busca, muestra la sugerencia y al elegirla emite el lugar', async () => {
    const fixture = await setup(async (url) => {
      expect(url).toContain('nominatim.openstreetmap.org');
      return new Response(JSON.stringify(nominatimBody), { status: 200 });
    });
    const emitted: unknown[] = [];
    fixture.componentInstance.selected.subscribe((r) => emitted.push(r));
    const input: HTMLInputElement = fixture.nativeElement.querySelector('input');
    input.focus();
    input.value = 'san miguel tenochtitlan';
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    await new Promise((r) => setTimeout(r, 50));
    fixture.detectChanges();
    await fixture.whenStable();
    const option = document.querySelector('mat-option') as HTMLElement;
    expect(option?.textContent).toContain('San Miguel Tenochtitlan');
    option.click();
    fixture.detectChanges();
    expect(emitted).toEqual([{ label: nominatimBody[0].display_name, latitude: 19.7588, longitude: -99.9203 }]);
  });

  it('al escribir sugiere con Photon sin presionar Enter', async () => {
    const fixture = await setup(async (url) => {
      expect(url).toContain('photon.komoot.io');
      return new Response(JSON.stringify({ features: [
        { geometry: { coordinates: [-99.16, 19.43] }, properties: { name: 'Oficinas Reforma', city: 'CDMX', country: 'México' } }] }), { status: 200 });
    });
    const input: HTMLInputElement = fixture.nativeElement.querySelector('input');
    input.focus();
    input.value = 'oficinas reforma';
    input.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 600));
    fixture.detectChanges();
    await fixture.whenStable();
    expect(document.querySelector('mat-option')?.textContent).toContain('Oficinas Reforma, CDMX, México');
  });
});
