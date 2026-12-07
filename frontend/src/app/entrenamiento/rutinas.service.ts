import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface AlumnoBuscado {
  id: number;
  nombre: string;
  apellido: string;
  email: string | null;
  estado: string;
}

export interface ResumenRutina {
  id: number;
  nombre: string;
  objetivo: string | null;
  estado: 'ACTIVA' | 'ARCHIVADA';
  versionPublicada: number | null;
  borradorPendiente: boolean;
  actualizadaEn: string;
}

export interface SerieVista {
  numero: number;
  repeticiones: number | null;
  segundos: number | null;
  pesoSugerido: number | null;
}

export interface EjercicioDelDia {
  id: number;
  ejercicioId: number;
  nombre: string;
  medida: 'REPETICIONES' | 'TIEMPO';
  equipo: string;
  descansoSeg: number | null;
  nota: string | null;
  /** El que se muestra: el de la rutina si hay, si no el del ejercicio. */
  videoUrl: string | null;
  /** Solo el de la rutina (para editarlo). */
  videoPropio: string | null;
  series: SerieVista[];
  /** Códigos de los músculos (para el mapa muscular, ADR-0017). Opcionales: un backend viejo no los manda. */
  principales?: string[];
  secundarios?: string[];
}

export interface DiaVista {
  id: number;
  nombre: string;
  ejercicios: EjercicioDelDia[];
}

export interface VersionRutina {
  id: number;
  numero: number | null;
  estado: 'BORRADOR' | 'PUBLICADA' | 'ANTERIOR';
  vigenteDesde: string | null;
  vigenteHasta: string | null;
  publicadaEn: string | null;
  dias: DiaVista[];
}

export interface DetalleRutina {
  id: number;
  alumnoId: number;
  alumno: string;
  nombre: string;
  objetivo: string | null;
  estado: 'ACTIVA' | 'ARCHIVADA';
  publicada: VersionRutina | null;
  borrador: VersionRutina | null;
  versiones: { id: number; numero: number; publicadaEn: string }[];
}

/** Lo que se manda al guardar el borrador. */
export interface ContenidoRutina {
  vigenteDesde: string | null;
  vigenteHasta: string | null;
  dias: {
    nombre: string;
    ejercicios: {
      ejercicioId: number;
      descansoSeg: number | null;
      nota: string | null;
      videoUrl: string | null;
      series: {
        repeticiones: number | null;
        segundos: number | null;
        pesoSugerido: number | null;
      }[];
    }[];
  }[];
}

export type ResultadoRutina =
  { tipo: 'ok' } | { tipo: 'errores'; errores: string[] } | { tipo: 'conflicto'; mensaje: string };

/** Rutinas de los alumnos (ADR-0012). El backend exige rol de profesor o administrador. */
@Injectable({ providedIn: 'root' })
export class RutinasService {
  private readonly http = inject(HttpClient);

  buscarAlumnos(texto: string): Promise<AlumnoBuscado[]> {
    return firstValueFrom(
      this.http.get<AlumnoBuscado[]>('/api/rutinas/alumnos', { params: { q: texto.trim() } }),
    );
  }

  deAlumno(alumnoId: number): Promise<ResumenRutina[]> {
    return firstValueFrom(this.http.get<ResumenRutina[]>('/api/rutinas', { params: { alumnoId } }));
  }

  async crear(alumnoId: number, nombre: string, objetivo: string): Promise<number> {
    const r = await firstValueFrom(
      this.http.post<{ id: number }>('/api/rutinas', {
        alumnoId,
        nombre,
        objetivo: objetivo.trim() || null,
      }),
    );
    return r.id;
  }

  ver(id: number): Promise<DetalleRutina> {
    return firstValueFrom(this.http.get<DetalleRutina>(`/api/rutinas/${id}`));
  }

  guardarBorrador(id: number, contenido: ContenidoRutina): Promise<ResultadoRutina> {
    return this.ejecutar(this.http.put(`/api/rutinas/${id}/borrador`, contenido));
  }

  publicar(id: number): Promise<ResultadoRutina> {
    return this.ejecutar(this.http.post(`/api/rutinas/${id}/publicar`, {}));
  }

  async descartarBorrador(id: number): Promise<void> {
    await firstValueFrom(this.http.delete(`/api/rutinas/${id}/borrador`));
  }

  async cambiarActiva(id: number, activa: boolean): Promise<void> {
    await firstValueFrom(this.http.put(`/api/rutinas/${id}/activa`, { activa }));
  }

  private async ejecutar(pedido: ReturnType<HttpClient['put']>): Promise<ResultadoRutina> {
    try {
      await firstValueFrom(pedido);
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 400) {
        return { tipo: 'errores', errores: error.error?.errores ?? ['Revisá los datos'] };
      }
      if (error instanceof HttpErrorResponse && error.status === 409) {
        return { tipo: 'conflicto', mensaje: error.error?.error ?? 'No se pudo' };
      }
      throw error;
    }
  }
}
