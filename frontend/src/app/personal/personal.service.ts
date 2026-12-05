import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Alguien del personal (GET /api/personal). */
export interface Miembro {
  id: number;
  email: string;
  nombre: string;
  estado: string;
  roles: string[];
  /** ACEPTADA = ya entra; PENDIENTE = todavía puede usar el enlace; VENCIDA = hay que reenviarla. */
  invitacion: 'ACEPTADA' | 'PENDIENTE' | 'VENCIDA';
}

export interface RolInvitable {
  codigo: string;
  nombre: string;
}

export interface Personal {
  miembros: Miembro[];
  roles: RolInvitable[];
}

export type ResultadoInvitar = { tipo: 'ok' } | { tipo: 'errores'; errores: string[] };
export type ResultadoReenviar = { tipo: 'ok' } | { tipo: 'error'; mensaje: string };

/** El personal del gimnasio (paso 3): verlo, invitar y reenviar invitaciones. */
@Injectable({ providedIn: 'root' })
export class PersonalService {
  private readonly http = inject(HttpClient);

  listar(): Promise<Personal> {
    return firstValueFrom(this.http.get<Personal>('/api/personal'));
  }

  async invitar(email: string, nombre: string, rol: string): Promise<ResultadoInvitar> {
    try {
      await firstValueFrom(this.http.post('/api/personal/invitar', { email, nombre, rol }));
      return { tipo: 'ok' };
    } catch (error) {
      const errores = erroresDe(error);
      if (errores) {
        return { tipo: 'errores', errores };
      }
      throw error;
    }
  }

  async reenviar(id: number): Promise<ResultadoReenviar> {
    try {
      await firstValueFrom(this.http.post<void>(`/api/personal/${id}/reenviar`, {}));
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 429) {
        return { tipo: 'error', mensaje: 'Esperá un minuto antes de volver a reenviarla.' };
      }
      if (error instanceof HttpErrorResponse && error.status === 409) {
        return { tipo: 'error', mensaje: 'Ya aceptó la invitación.' };
      }
      throw error;
    }
  }
}

/** Los "campo: motivo" del backend, sin el "campo:" (para mostrarlos tal cual). */
function erroresDe(error: unknown): string[] | null {
  if (
    error instanceof HttpErrorResponse &&
    (error.status === 400 || error.status === 409) &&
    Array.isArray(error.error?.errores)
  ) {
    return error.error.errores.map((e: unknown) => String(e).replace(/^[a-zA-Z]+:\s*/, ''));
  }
  return null;
}
