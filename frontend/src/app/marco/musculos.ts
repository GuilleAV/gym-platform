import type { DiaVista } from '../entrenamiento/rutinas.service';

/**
 * Junta los músculos de varios ejercicios: lo que trabaja un día (o toda la rutina). Un músculo que es principal en
 * algún ejercicio queda como principal; si solo aparece como secundario, queda secundario.
 */
export function musculosDe(dias: readonly DiaVista[]): {
  principales: string[];
  secundarios: string[];
} {
  const principales = new Set<string>();
  const secundarios = new Set<string>();
  for (const dia of dias) {
    for (const ej of dia.ejercicios) {
      ej.principales?.forEach((m) => principales.add(m));
      ej.secundarios?.forEach((m) => secundarios.add(m));
    }
  }
  return {
    principales: [...principales].sort(),
    secundarios: [...secundarios].filter((m) => !principales.has(m)).sort(),
  };
}
