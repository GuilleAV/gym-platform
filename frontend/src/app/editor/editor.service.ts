import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';
import { Bloque, Tema } from '../pagina-publica/pagina.modelos';

/** GET /api/pagina/borrador. */
export interface Borrador {
  contenido: { bloques: Bloque[] };
  /** true = el borrador tiene cambios que el público todavía no ve. */
  cambiosSinPublicar: boolean;
  /** Vacío si nunca se publicó. */
  publicadaEn: string;
  tema: Tema;
}

/** Una versión publicada (la actual o una anterior). */
export interface Version {
  id: number;
  estado: 'PUBLICADA' | 'ARCHIVADA';
  publicadaEn: string;
  publicadaPor: string;
}

export type Resultado = { tipo: 'ok' } | { tipo: 'errores'; errores: string[] };

/** El borrador de la página: guardar, publicar, historial (ADR-0009). */
@Injectable({ providedIn: 'root' })
export class EditorService {
  private readonly http = inject(HttpClient);

  borrador(): Promise<Borrador> {
    return firstValueFrom(this.http.get<Borrador>('/api/pagina/borrador'));
  }

  guardar(bloques: Bloque[]): Promise<Resultado> {
    return this.conErrores(this.http.put<void>('/api/pagina/borrador', { bloques }));
  }

  publicar(): Promise<Resultado> {
    return this.conErrores(this.http.post<void>('/api/pagina/publicar', {}));
  }

  versiones(): Promise<Version[]> {
    return firstValueFrom(this.http.get<Version[]>('/api/pagina/versiones'));
  }

  /** Colores y logo: el backend lo permite solo al superadmin (ADR-0009 §3). */
  guardarTema(tema: Tema): Promise<Resultado> {
    return this.conErrores(this.http.put<void>('/api/pagina/tema', tema));
  }

  restaurar(id: number): Promise<Resultado> {
    return this.conErrores(this.http.post<void>(`/api/pagina/versiones/${id}/restaurar`, {}));
  }

  private async conErrores(pedido: Observable<unknown>): Promise<Resultado> {
    try {
      await firstValueFrom(pedido);
      return { tipo: 'ok' };
    } catch (error) {
      if (error instanceof HttpErrorResponse && Array.isArray(error.error?.errores)) {
        return { tipo: 'errores', errores: error.error.errores.map(String) };
      }
      throw error;
    }
  }
}
