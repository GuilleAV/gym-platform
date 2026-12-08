import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';
import {
  DatosSerie,
  FuenteDeEntrenamiento,
  MiHoy,
  ResultadoSerie,
  SesionEntrenamiento,
} from '../entrenamiento/mi-entrenamiento.service';

export interface Tarjeta {
  id: number;
  alias: string;
  desdeMs: number;
}

export interface Tablero {
  presentes: number;
  tarjetas: Tarjeta[];
}

export type ResultadoPin =
  | { tipo: 'ok'; nombre: string; autorizacion?: string }
  | { tipo: 'incorrecto'; mensaje: string }
  | { tipo: 'bloqueado'; mensaje: string };

export interface Terminal {
  id: number;
  nombre: string;
  estado: 'PENDIENTE' | 'ACTIVA' | 'REVOCADA';
  ultimoUsoMs: number | null;
  creadaMs: number | null;
}

export interface CodigoDeTerminal {
  id: number;
  codigo: string;
  venceMs: number;
}

export interface MiKiosco {
  tienePin: boolean;
  alias: string | null;
  visible: boolean;
  aliasSugerido: string;
}

/** Header con la autorización temporal que abre el PIN (ADR-0016 §5). Vive solo en memoria. */
const AUTORIZACION = 'X-Kiosco-Autorizacion';

/**
 * El kiosco (ADR-0016). La tablet se identifica con su cookie HttpOnly (la manda el navegador solo); lo de un
 * alumno, con la autorización que devuelve el PIN.
 */
@Injectable({ providedIn: 'root' })
export class KioscoService {
  private readonly http = inject(HttpClient);

  /** El nombre de esta tablet, o null si no está autorizada. */
  async terminal(): Promise<string | null> {
    try {
      return (await firstValueFrom(this.http.get<{ nombre: string }>('/api/kiosco/terminal')))
        .nombre;
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 401) return null;
      throw error;
    }
  }

  async enrolar(codigo: string): Promise<boolean> {
    try {
      await firstValueFrom(this.http.post('/api/kiosco/enrolar', { codigo: codigo.trim() }));
      return true;
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) return false;
      throw error;
    }
  }

  tablero(): Promise<Tablero> {
    return firstValueFrom(this.http.get<Tablero>('/api/kiosco/tablero'));
  }

  entrada(dni: string, pin: string): Promise<ResultadoPin> {
    return this.conPin(this.http.post<{ nombre: string }>('/api/kiosco/entrada', { dni, pin }));
  }

  /** Abre la autorización temporal con la tarjeta del tablero o con el DNI. */
  abrir(identificacion: { dni?: string; tarjeta?: number }, pin: string): Promise<ResultadoPin> {
    return this.conPin(
      this.http.post<{ nombre: string; autorizacion: string }>('/api/kiosco/abrir', {
        ...identificacion,
        pin,
      }),
    );
  }

  hoy(autorizacion: string): Promise<MiHoy> {
    return firstValueFrom(
      this.http.get<MiHoy>('/api/kiosco/yo/hoy', { headers: this.cabecera(autorizacion) }),
    );
  }

  async empezar(autorizacion: string, diaId: number): Promise<number> {
    const r = await firstValueFrom(
      this.http.post<{ id: number }>(
        '/api/kiosco/yo/sesiones',
        { diaId },
        { headers: this.cabecera(autorizacion) },
      ),
    );
    return r.id;
  }

  async salir(autorizacion: string): Promise<void> {
    await firstValueFrom(
      this.http.post('/api/kiosco/yo/salir', {}, { headers: this.cabecera(autorizacion) }),
    );
  }

  async cerrar(autorizacion: string): Promise<void> {
    try {
      await firstValueFrom(
        this.http.post('/api/kiosco/yo/cerrar', {}, { headers: this.cabecera(autorizacion) }),
      );
    } catch {
      // Si no se pudo avisar, igual se cierra sola a los 2 minutos.
    }
  }

  /**
   * La sesión de entrenamiento vista desde la tablet: la misma pantalla que el celular (FuenteDeEntrenamiento).
   * Si el servidor dice que la autorización se cerró (401), avisa con {@code alCerrarse} para volver al tablero.
   */
  fuente(autorizacion: string, alCerrarse: () => void): FuenteDeEntrenamiento {
    const headers = this.cabecera(autorizacion);
    const vigilar = async <T>(promesa: Promise<T>): Promise<T> => {
      try {
        return await promesa;
      } catch (error) {
        if (error instanceof HttpErrorResponse && error.status === 401) alCerrarse();
        throw error;
      }
    };
    const cambio = async (pedido: Observable<{ version: number }>): Promise<ResultadoSerie> => {
      try {
        return { tipo: 'ok', version: (await vigilar(firstValueFrom(pedido))).version };
      } catch (error) {
        if (error instanceof HttpErrorResponse && error.status === 409)
          return { tipo: 'conflicto' };
        if (error instanceof HttpErrorResponse && error.status === 400) {
          return { tipo: 'errores', errores: error.error?.errores ?? ['Revisá los datos'] };
        }
        throw error;
      }
    };
    return {
      sesion: (id: number) =>
        vigilar(
          firstValueFrom(
            this.http.get<SesionEntrenamiento>(`/api/kiosco/yo/sesiones/${id}`, { headers }),
          ),
        ),
      registrar: (sesionId: number, datos: DatosSerie, version: number) =>
        cambio(
          this.http.put<{ version: number }>(
            `/api/kiosco/yo/sesiones/${sesionId}/series`,
            { ...datos, version },
            { headers },
          ),
        ),
      terminar: (sesionId: number, version: number) =>
        cambio(
          this.http.post<{ version: number }>(
            `/api/kiosco/yo/sesiones/${sesionId}/terminar`,
            { version },
            { headers },
          ),
        ),
    };
  }

  // ------------------------------------------------------------- administración y alumno

  terminales(): Promise<Terminal[]> {
    return firstValueFrom(this.http.get<Terminal[]>('/api/kiosco/terminales'));
  }

  crearTerminal(nombre: string): Promise<CodigoDeTerminal> {
    return firstValueFrom(
      this.http.post<CodigoDeTerminal>('/api/kiosco/terminales', { nombre: nombre.trim() }),
    );
  }

  nuevoCodigo(id: number): Promise<CodigoDeTerminal> {
    return firstValueFrom(
      this.http.post<CodigoDeTerminal>(`/api/kiosco/terminales/${id}/codigo`, {}),
    );
  }

  async revocar(id: number): Promise<void> {
    await firstValueFrom(this.http.post(`/api/kiosco/terminales/${id}/revocar`, {}));
  }

  miKiosco(): Promise<MiKiosco> {
    return firstValueFrom(this.http.get<MiKiosco>('/api/mi-kiosco'));
  }

  /** @returns la lista de errores (vacía si se guardó) */
  async guardarMiKiosco(datos: {
    pin: string | null;
    alias: string;
    visible: boolean;
  }): Promise<string[]> {
    return this.errores(this.http.put('/api/mi-kiosco', datos));
  }

  pinDesdeElMostrador(alumnoId: number, pin: string): Promise<string[]> {
    return this.errores(this.http.put(`/api/alumnos/${alumnoId}/pin-kiosco`, { pin }));
  }

  private async errores(pedido: Observable<unknown>): Promise<string[]> {
    try {
      await firstValueFrom(pedido);
      return [];
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 400)
        return error.error?.errores ?? ['Revisá los datos'];
      throw error;
    }
  }

  private async conPin(
    pedido: Observable<{ nombre: string; autorizacion?: string }>,
  ): Promise<ResultadoPin> {
    try {
      const r = await firstValueFrom(pedido);
      return { tipo: 'ok', nombre: r.nombre, autorizacion: r.autorizacion };
    } catch (error) {
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        error.error?.motivo === 'PIN'
      ) {
        return { tipo: 'incorrecto', mensaje: error.error.error };
      }
      // ACC-04: el gimnasio frena la entrada de quien debe una cuota vencida (ADR-0018).
      if (
        error instanceof HttpErrorResponse &&
        error.status === 403 &&
        error.error?.motivo === 'DEUDA'
      ) {
        return { tipo: 'bloqueado', mensaje: error.error.error };
      }
      if (error instanceof HttpErrorResponse && error.status === 429) {
        return { tipo: 'bloqueado', mensaje: error.error?.error ?? 'Demasiados intentos.' };
      }
      throw error;
    }
  }

  private cabecera(autorizacion: string): HttpHeaders {
    return new HttpHeaders({ [AUTORIZACION]: autorizacion });
  }
}
