import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';

export interface FichaProfesor {
  usuarioId: number;
  nombre: string;
  email: string;
  estadoCuenta: 'PENDIENTE' | 'ACTIVO' | 'SUSPENDIDO';
  celular: string | null;
  formacion: string | null;
  especialidades: string | null;
  presentacion: string | null;
  visibleEnWeb: boolean;
  tieneFicha: boolean;
}

export interface DatosProfesor {
  celular: string | null;
  formacion: string | null;
  especialidades: string | null;
  presentacion: string | null;
}

export interface Postulacion {
  id: number;
  nombre: string;
  apellido: string;
  email: string;
  celular: string;
  formacion: string;
  especialidades: string;
  presentacion: string | null;
  confirmadaMs: number;
}

export type ResultadoProfesor =
  | { tipo: 'ok' }
  | { tipo: 'errores'; errores: string[] }
  | { tipo: 'conflicto'; mensaje: string }
  | { tipo: 'no-encontrada' };

/** Profesores (ADR-0013): fichas, postulaciones y el perfil propio del profesor. */
@Injectable({ providedIn: 'root' })
export class ProfesoresService {
  private readonly http = inject(HttpClient);

  listar(): Promise<FichaProfesor[]> {
    return firstValueFrom(this.http.get<FichaProfesor[]>('/api/profesores'));
  }

  guardar(usuarioId: number, datos: DatosProfesor): Promise<ResultadoProfesor> {
    return this.cambio(this.http.put(`/api/profesores/${usuarioId}`, datos));
  }

  cambiarVisible(usuarioId: number, visible: boolean): Promise<ResultadoProfesor> {
    return this.cambio(this.http.put(`/api/profesores/${usuarioId}/visible`, { visible }));
  }

  postulaciones(): Promise<Postulacion[]> {
    return firstValueFrom(this.http.get<Postulacion[]>('/api/profesores/postulaciones'));
  }

  aprobar(id: number): Promise<ResultadoProfesor> {
    return this.cambio(this.http.post(`/api/profesores/postulaciones/${id}/aprobar`, {}));
  }

  rechazar(id: number, motivo: string): Promise<ResultadoProfesor> {
    return this.cambio(
      this.http.post(`/api/profesores/postulaciones/${id}/rechazar`, {
        motivo: motivo.trim() || null,
      }),
    );
  }

  miFicha(): Promise<FichaProfesor> {
    return firstValueFrom(this.http.get<FichaProfesor>('/api/mi-perfil-profesor'));
  }

  guardarMiFicha(datos: DatosProfesor): Promise<ResultadoProfesor> {
    return this.cambio(this.http.put('/api/mi-perfil-profesor', datos));
  }

  private async cambio(pedido: Observable<unknown>): Promise<ResultadoProfesor> {
    try {
      await firstValueFrom(pedido);
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse) {
        if (error.status === 400) return { tipo: 'errores', errores: error.error?.errores ?? [] };
        if (error.status === 409)
          return { tipo: 'conflicto', mensaje: error.error?.error ?? 'No se pudo' };
        if (error.status === 404) return { tipo: 'no-encontrada' };
      }
      throw error;
    }
  }
}
