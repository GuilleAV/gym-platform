import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** El superadmin conectado (GET /api/panel/sesion/yo). */
export interface Superadmin {
  email: string;
  nombre: string;
}

/** Un gimnasio en la lista del panel (GET /api/panel/gimnasios). */
export interface ResumenGimnasio {
  id: number;
  slug: string;
  nombre: string;
  estado: string;
  dominios: string[];
}

/** Lo que se completa en "Nuevo gimnasio". */
export interface NuevoGimnasio {
  slug: string;
  nombre: string;
  dominio: string;
  emailAdministrador: string;
  nombreAdministrador: string;
}

export type ResultadoIngresoPanel =
  { tipo: 'ok' } | { tipo: 'invalido' } | { tipo: 'bloqueado'; segundos: number };

/** 'errores' trae los mensajes "campo: motivo" del backend (400 o 409). */
export type ResultadoAlta = { tipo: 'ok'; url: string } | { tipo: 'errores'; errores: string[] };

/**
 * Lo que hace el superadmin en el panel de la plataforma (ADR-0003): entrar, ver los gimnasios y crear uno.
 *
 * Es un servicio aparte del de la sesión del gimnasio porque son dos mundos distintos: otra cuenta (la del
 * catálogo), otros endpoints (/api/panel/**) y otro dominio. Nunca manda un id de gimnasio para "elegir" uno.
 */
@Injectable({ providedIn: 'root' })
export class PanelService {
  private readonly http = inject(HttpClient);

  readonly superadmin = signal<Superadmin | null>(null);
  readonly gimnasios = signal<ResumenGimnasio[]>([]);

  /** Al abrir el panel: ¿ya hay sesión? Si hay, trae la lista de gimnasios. */
  async cargar(): Promise<void> {
    try {
      this.superadmin.set(await firstValueFrom(this.http.get<Superadmin>('/api/panel/sesion/yo')));
    } catch (error) {
      if (esEstado(error, 401)) {
        this.superadmin.set(null);
        return;
      }
      throw error;
    }
    await this.listar();
  }

  async ingresar(email: string, clave: string): Promise<ResultadoIngresoPanel> {
    try {
      await firstValueFrom(this.http.post<void>('/api/panel/sesion/ingresar', { email, clave }));
    } catch (error) {
      if (esEstado(error, 401) || esEstado(error, 400)) {
        return { tipo: 'invalido' };
      }
      if (error instanceof HttpErrorResponse && error.status === 429) {
        const segundos = Number(error.headers.get('Retry-After'));
        return {
          tipo: 'bloqueado',
          segundos: Number.isFinite(segundos) && segundos > 0 ? segundos : 60,
        };
      }
      throw error;
    }
    await this.refrescarCsrf(); // al entrar, el backend cambia el token CSRF
    await this.cargar();
    return { tipo: 'ok' };
  }

  async salir(): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/panel/sesion/salir', {}));
    this.superadmin.set(null);
    this.gimnasios.set([]);
    await this.refrescarCsrf();
  }

  async listar(): Promise<void> {
    this.gimnasios.set(
      await firstValueFrom(this.http.get<ResumenGimnasio[]>('/api/panel/gimnasios')),
    );
  }

  async crear(pedido: NuevoGimnasio): Promise<ResultadoAlta> {
    try {
      const creado = await firstValueFrom(
        this.http.post<{ url: string }>('/api/panel/gimnasios', pedido),
      );
      await this.listar();
      return { tipo: 'ok', url: creado.url };
    } catch (error) {
      if (
        error instanceof HttpErrorResponse &&
        (error.status === 400 || error.status === 409) &&
        Array.isArray(error.error?.errores)
      ) {
        return { tipo: 'errores', errores: error.error.errores.map(String) };
      }
      throw error;
    }
  }

  private async refrescarCsrf(): Promise<void> {
    await firstValueFrom(this.http.get<void>('/api/panel/sesion/csrf'));
  }
}

function esEstado(error: unknown, estado: number): boolean {
  return error instanceof HttpErrorResponse && error.status === estado;
}

/**
 * Sugiere un slug a partir del nombre: "Gym Sur Córdoba" → "gym-sur-cordoba". Sin acentos ni espacios,
 * porque el slug va en la base y en las URLs. El superadmin lo puede cambiar.
 */
export function sugerirSlug(nombre: string): string {
  return nombre
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '') // saca los acentos (la "ó" pasa a "o" + un acento suelto, que se borra)
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 50);
}
