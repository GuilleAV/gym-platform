import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';
import { DetalleRutina, DiaVista } from './rutinas.service';

export interface SerieHecha {
  rutinaEjercicioId: number;
  numero: number;
  repeticiones: number | null;
  segundos: number | null;
  peso: number | null;
}

export interface SesionEntrenamiento {
  id: number;
  rutinaId: number;
  rutina: string;
  numeroVersion: number;
  fecha: string;
  estado: 'EN_CURSO' | 'TERMINADA';
  /** Para el bloqueo optimista: se manda en cada cambio. */
  version: number;
  plan: DiaVista;
  series: SerieHecha[];
  /** Por id del ejercicio del catálogo (JSON: la clave llega como texto). */
  laVezPasada: Record<string, SerieHecha[]>;
}

export interface MiHoy {
  rutinas: DetalleRutina[];
  sesionEnCurso: number | null;
}

export interface EjercicioHecho {
  ejercicioId: number;
  nombre: string;
  medida: 'REPETICIONES' | 'TIEMPO';
  dias: number;
}

export interface PuntoDeProgreso {
  fecha: string;
  pesoMaximo: number | null;
  repeticionesMaximas: number | null;
  segundosMaximos: number | null;
  volumen: number;
  series: number;
}

export interface DatosSerie {
  rutinaEjercicioId: number;
  numero: number;
  repeticiones: number | null;
  segundos: number | null;
  peso: number | null;
}

export type ResultadoSerie =
  { tipo: 'ok'; version: number } | { tipo: 'conflicto' } | { tipo: 'errores'; errores: string[] };

/**
 * Lo que necesita la pantalla de una sesión de entrenamiento. Lo implementan el celular (este servicio) y el kiosco
 * (con la autorización del PIN): la misma pantalla y la misma lógica para los dos (ADR-0016).
 */
export interface FuenteDeEntrenamiento {
  sesion(id: number): Promise<SesionEntrenamiento>;
  registrar(sesionId: number, datos: DatosSerie, version: number): Promise<ResultadoSerie>;
  terminar(sesionId: number, version: number): Promise<ResultadoSerie>;
}

/**
 * El alumno entrena (ADR-0012 §4). Ninguna llamada manda el id del alumno: el backend lo saca de la sesión.
 */
@Injectable({ providedIn: 'root' })
export class MiEntrenamientoService implements FuenteDeEntrenamiento {
  private readonly http = inject(HttpClient);

  hoy(): Promise<MiHoy> {
    return firstValueFrom(this.http.get<MiHoy>('/api/mi-entrenamiento'));
  }

  async empezar(diaId: number): Promise<number> {
    const r = await firstValueFrom(
      this.http.post<{ id: number }>('/api/mi-entrenamiento/sesiones', { diaId }),
    );
    return r.id;
  }

  sesion(id: number): Promise<SesionEntrenamiento> {
    return firstValueFrom(
      this.http.get<SesionEntrenamiento>(`/api/mi-entrenamiento/sesiones/${id}`),
    );
  }

  registrar(sesionId: number, datos: DatosSerie, version: number): Promise<ResultadoSerie> {
    return this.cambio(
      this.http.put<{ version: number }>(`/api/mi-entrenamiento/sesiones/${sesionId}/series`, {
        ...datos,
        version,
      }),
    );
  }

  terminar(sesionId: number, version: number): Promise<ResultadoSerie> {
    return this.cambio(
      this.http.post<{ version: number }>(`/api/mi-entrenamiento/sesiones/${sesionId}/terminar`, {
        version,
      }),
    );
  }

  ejercicios(): Promise<EjercicioHecho[]> {
    return firstValueFrom(this.http.get<EjercicioHecho[]>('/api/mi-entrenamiento/progreso'));
  }

  progreso(ejercicioId: number): Promise<PuntoDeProgreso[]> {
    return firstValueFrom(
      this.http.get<PuntoDeProgreso[]>(`/api/mi-entrenamiento/progreso/${ejercicioId}`),
    );
  }

  private async cambio(pedido: Observable<{ version: number }>): Promise<ResultadoSerie> {
    try {
      const r = await firstValueFrom(pedido);
      return { tipo: 'ok', version: r.version };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 409) return { tipo: 'conflicto' };
      if (error instanceof HttpErrorResponse && error.status === 400) {
        return { tipo: 'errores', errores: error.error?.errores ?? ['Revisá los datos'] };
      }
      throw error;
    }
  }
}
