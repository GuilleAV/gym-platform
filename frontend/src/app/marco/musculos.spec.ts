import type { DiaVista, EjercicioDelDia } from '../entrenamiento/rutinas.service';
import { musculosDe } from './musculos';

const ej = (principales: string[], secundarios: string[] = []) =>
  ({ principales, secundarios }) as unknown as EjercicioDelDia;

describe('musculosDe', () => {
  it('junta los músculos de todos los ejercicios; principal gana sobre secundario', () => {
    const dias: DiaVista[] = [
      { id: 1, nombre: 'Piernas', ejercicios: [ej(['CUADRICEPS'], ['GLUTEOS']), ej(['GLUTEOS'])] },
      { id: 2, nombre: 'Core', ejercicios: [ej(['ABDOMINALES'], ['OBLICUOS', 'CUADRICEPS'])] },
    ];
    expect(musculosDe(dias)).toEqual({
      principales: ['ABDOMINALES', 'CUADRICEPS', 'GLUTEOS'],
      secundarios: ['OBLICUOS'],
    });
  });

  it('sin datos de músculos (backend viejo), queda vacío', () => {
    const dias = [{ id: 1, nombre: 'A', ejercicios: [{} as EjercicioDelDia] }];
    expect(musculosDe(dias)).toEqual({ principales: [], secundarios: [] });
  });
});
