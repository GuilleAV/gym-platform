import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Una foto del gimnasio (GET /api/media). */
export interface Foto {
  id: string;
  /** PROCESANDO y EN_PROCESO: todavía se están generando las versiones. */
  estado: 'PROCESANDO' | 'EN_PROCESO' | 'LISTO' | 'ERROR';
  visibilidad: 'PUBLICA' | 'PRIVADA';
  ancho: number | null;
  alto: number | null;
  bytesTotales: number;
  error: string | null;
  creadoEn: string;
}

export type Variante = 'original' | '320' | '800' | '1600';
export type ResultadoSubida = { tipo: 'ok'; id: string } | { tipo: 'error'; mensaje: string };

/** Mismo tope que el backend: avisar antes de subir 30 MB para nada. */
export const TAMANIO_MAXIMO_BYTES = 20 * 1024 * 1024;

/** Las fotos de la página (ADR-0004): listar, subir, borrar y armar la dirección de cada versión. */
@Injectable({ providedIn: 'root' })
export class FotosService {
  private readonly http = inject(HttpClient);

  listar(): Promise<Foto[]> {
    return firstValueFrom(this.http.get<Foto[]>('/api/media'));
  }

  async subir(archivo: File, publica: boolean): Promise<ResultadoSubida> {
    if (archivo.size > TAMANIO_MAXIMO_BYTES) {
      return { tipo: 'error', mensaje: 'Pesa más de 20 MB' };
    }
    // FormData = el mismo formato que un <form> con un archivo (multipart/form-data). El navegador arma los
    // encabezados solo: no hay que poner Content-Type a mano.
    const datos = new FormData();
    datos.append('archivo', archivo);
    datos.append('visibilidad', publica ? 'PUBLICA' : 'PRIVADA');
    try {
      const r = await firstValueFrom(this.http.post<{ id: string }>('/api/media', datos));
      return { tipo: 'ok', id: r.id };
    } catch (error) {
      if (error instanceof HttpErrorResponse && Array.isArray(error.error?.errores)) {
        return {
          tipo: 'error',
          mensaje: String(error.error.errores[0]).replace(/^archivo:\s*/, ''),
        };
      }
      return { tipo: 'error', mensaje: 'No se pudo subir. Probá de nuevo.' };
    }
  }

  async borrar(id: string): Promise<void> {
    await firstValueFrom(this.http.delete<void>(`/api/media/${id}`));
  }

  /** La dirección de una versión. La de 320 px sirve para miniaturas; la de 1600, para pantallas grandes. */
  url(id: string, variante: Variante): string {
    return `/api/media/${id}/${variante}`;
  }
}
