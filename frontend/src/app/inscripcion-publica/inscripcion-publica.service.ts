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

/** Lo que completa quien se postula como profesor en /postulacion (ADR-0013). */
export interface FormularioPostulacion {
  nombre: string;
  apellido: string;
  email: string;
  celular: string;
  formacion: string;
  especialidades: string;
  presentacion: string;
  sitioWeb: string;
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
  enviar(formulario: FormularioInscripcion): Promise<ResultadoSolicitud> {
    return this.mandar('/api/inscripcion/solicitud', formulario);
  }

  /** La postulación de profesores: mismo recorrido y mismas respuestas que la inscripción. */
  postular(formulario: FormularioPostulacion): Promise<ResultadoSolicitud> {
    return this.mandar('/api/postulacion', formulario);
  }

  private async mandar(url: string, formulario: object): Promise<ResultadoSolicitud> {
    try {
      await firstValueFrom(this.http.post<void>(url, formulario));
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
  async confirmar(
    token: string,
    tipo: 'inscripcion' | 'postulacion' = 'inscripcion',
  ): Promise<boolean> {
    const url =
      tipo === 'postulacion' ? '/api/postulacion/confirmar' : '/api/inscripcion/confirmar';
    try {
      await firstValueFrom(this.http.post<void>(url, { token }));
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
