import { parseLatLng, validLatLng } from './map-inline.component';

describe('coordenadas escritas a mano', () => {
  it('acepta lat, lng con coma, punto y coma o espacio', () => {
    expect(parseLatLng('19.7592, -99.913946')).toEqual({ latitude: 19.7592, longitude: -99.913946 });
    expect(parseLatLng('19.7592;-99.9139')).toEqual({ latitude: 19.7592, longitude: -99.9139 });
    expect(parseLatLng(' 19.7592  -99.9139 ')).toEqual({ latitude: 19.7592, longitude: -99.9139 });
  });

  it('rechaza fuera de rango o incompleto', () => {
    expect(parseLatLng('19.7592, -459.913946')).toBeNull();
    expect(parseLatLng('95, 10')).toBeNull();
    expect(parseLatLng('19.75')).toBeNull();
    expect(parseLatLng('abc, def')).toBeNull();
    expect(validLatLng(19.7, -99.9)).toBeTrue();
  });
});
