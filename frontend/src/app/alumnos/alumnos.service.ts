import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';
import { DatosFicha } from '../ficha/ficha.modelos';
import { ResumenInscripcion } from '../recepcion/inscripciones.service';

export type EstadoAlumno = 'FICHA_INCOMPLETA' | 'EN_REVISION' | 'ACTIVO' | 'INACTIVO';

export const ESTADOS_ALUMNO: { valor: EstadoAlumno; texto: string }[] = [
  { valor: 'ACTIVO', texto: 'Activos' },
  { valor: 'FICHA_INCOMPLETA', texto: 'Ficha incompleta' },
  { valor: 'EN_REVISION', texto: 'En revisión' },
  { valor: 'INACTIVO', texto: 'Dados de baja' },
];

export interface FilaAlumno {
  id: number;
  nombre: string;
  apellido: string;
  email: string | null;
  celular: string;
  dni: string | null;
  estado: EstadoAlumno;
  tieneCuenta: boolean;
}

export interface ListaAlumnos {
  alumnos: FilaAlumno[];
  total: number;
  pagina: number;
  porPagina: number;
}

export interface DetalleAlumno {
  id: number;
  nombre: string;
  apellido: string;
  email: string | null;
  celular: string;
  fechaNacimiento: string;
  esMenor: boolean;
  estado: EstadoAlumno;
  tieneCuenta: boolean;
  inscripcionId: number | null;
  estadoInscripcion: string | null;
  ficha: DatosFicha;
}

export interface EdicionAlumno {
  nombre: string;
  apellido: string;
  celular: string;
  fechaNacimiento: string;
  ficha: DatosFicha;
}

export type Resultado =
  | { tipo: 'ok' }
  | { tipo: 'errores'; errores: string[] }
  | { tipo: 'conflicto'; mensaje: string }
  | { tipo: 'no-encontrado' };

/** Gestión de alumnos y revisión final de fichas (ADR-0014). Administración y recepción. */
@Injectable({ providedIn: 'root' })
export class AlumnosService {
  private readonly http = inject(HttpClient);

  listar(texto: string, estado: EstadoAlumno | '', pagina: number): Promise<ListaAlumnos> {
    const params: Record<string, string | number> = { pagina };
    if (texto.trim()) params['q'] = texto.trim();
    if (estado) params['estado'] = estado;
    return firstValueFrom(this.http.get<ListaAlumnos>('/api/alumnos', { params }));
  }

  ver(id: number): Promise<DetalleAlumno> {
    return firstValueFrom(this.http.get<DetalleAlumno>(`/api/alumnos/${id}`));
  }

  editar(id: number, datos: EdicionAlumno): Promise<Resultado> {
    return this.cambio(this.http.put(`/api/alumnos/${id}`, datos));
  }

  darDeBaja(id: number, motivo: string): Promise<Resultado> {
    return this.cambio(
      this.http.post(`/api/alumnos/${id}/baja`, { motivo: motivo.trim() || null }),
    );
  }

  reactivar(id: number): Promise<Resultado> {
    return this.cambio(this.http.post(`/api/alumnos/${id}/reactivar`, {}));
  }

  enRevision(): Promise<ResumenInscripcion[]> {
    return firstValueFrom(
      this.http.get<ResumenInscripcion[]>('/api/inscripciones', {
        params: { estado: 'EN_REVISION' },
      }),
    );
  }

  aprobarRevision(inscripcionId: number): Promise<Resultado> {
    return this.cambio(this.http.post(`/api/inscripciones/${inscripcionId}/revision/aprobar`, {}));
  }

  pedirCorreccion(inscripcionId: number, motivo: string): Promise<Resultado> {
    return this.cambio(
      this.http.post(`/api/inscripciones/${inscripcionId}/revision/corregir`, {
        motivo: motivo.trim(),
      }),
    );
  }

  rechazarRevision(inscripcionId: number, motivo: string): Promise<Resultado> {
    return this.cambio(
      this.http.post(`/api/inscripciones/${inscripcionId}/revision/rechazar`, {
        motivo: motivo.trim() || null,
      }),
    );
  }

  private async cambio(pedido: Observable<unknown>): Promise<Resultado> {
    try {
      await firstValueFrom(pedido);
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse) {
        if (error.status === 400) return { tipo: 'errores', errores: error.error?.errores ?? [] };
        if (error.status === 409)
          return { tipo: 'conflicto', mensaje: error.error?.error ?? 'No se pudo' };
        if (error.status === 404) return { tipo: 'no-encontrado' };
      }
      throw error;
    }
  }
}
