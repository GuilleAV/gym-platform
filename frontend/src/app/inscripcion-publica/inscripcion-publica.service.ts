import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { InscripcionCargada } from '../recepcion/inscripciones.service';

/** Lo que completa el interesado en /inscripcion (ADR-0010). */
export interface FormularioInscripcion {
  nombre: string;
  apellido: string;
  email: string;
  celular: string;
  fechaNacimiento: string;
  /** Campo trampa: siempre vacío para una persona (la pantalla lo esconde). */
  sitioWeb: string;
  /** La solución del desafío antirrobots, como la arma el widget. */
  altcha: string;
}

export type ResultadoSolicitud =
  { tipo: 'ok' } | { tipo: 'errores'; errores: string[] } | { tipo: 'limite'; mensaje: string };

/** Una solicitud confirmada, en la bandeja de la recepción. */
export interface SolicitudPendiente {
  id: number;
  nombre: string;
  apellido: string;
  email: string;
  celular: string;
  fechaNacimiento: string;
  esMenor: boolean;
  confirmadaMs: number;
}

export type ResultadoAprobar =
  | { tipo: 'ok'; inscripcion: InscripcionCargada }
  | { tipo: 'conflicto'; mensaje: string }
  | { tipo: 'no-encontrada' };

@Injectable({ providedIn: 'root' })
export class InscripcionPublicaService {
  private readonly http = inject(HttpClient);

  /** El backend responde lo mismo exista o no el correo: acá nunca se sabe si ya estaba registrado. */
  async enviar(formulario: FormularioInscripcion): Promise<ResultadoSolicitud> {
    try {
      await firstValueFrom(this.http.post<void>('/api/inscripcion/solicitud', formulario));
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 400) {
        return { tipo: 'errores', errores: error.error?.errores ?? ['Revisá los datos'] };
      }
      if (error instanceof HttpErrorResponse && error.status === 429) {
        return {
          tipo: 'limite',
          mensaje: error.error?.error ?? 'Demasiados pedidos. Probá más tarde.',
        };
      }
      throw error;
    }
  }

  /** true si el enlace del correo sirvió; false si no existe, venció o ya se usó. */
  async confirmar(token: string): Promise<boolean> {
    try {
      await firstValueFrom(this.http.post<void>('/api/inscripcion/confirmar', { token }));
      return true;
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) {
        return false;
      }
      throw error;
    }
  }

  // --------------------------------------------------------------- la bandeja (recepción)

  solicitudes(): Promise<SolicitudPendiente[]> {
    return firstValueFrom(this.http.get<SolicitudPendiente[]>('/api/inscripciones/solicitudes'));
  }

  async aprobar(id: number): Promise<ResultadoAprobar> {
    try {
      const inscripcion = await firstValueFrom(
        this.http.post<InscripcionCargada>(`/api/inscripciones/solicitudes/${id}/aprobar`, {}),
      );
      return { tipo: 'ok', inscripcion };
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 409) {
        return { tipo: 'conflicto', mensaje: error.error?.error ?? 'No se pudo aprobar' };
      }
      if (error instanceof HttpErrorResponse && error.status === 404) {
        return { tipo: 'no-encontrada' };
      }
      throw error;
    }
  }

  /** false si ya no estaba pendiente (otra persona la resolvió recién). */
  async rechazar(id: number, motivo: string): Promise<boolean> {
    try {
      await firstValueFrom(
        this.http.post<void>(`/api/inscripciones/solicitudes/${id}/rechazar`, {
          motivo: motivo.trim() || null,
        }),
      );
      return true;
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) {
        return false;
      }
      throw error;
    }
  }
}
