import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { isPlatformServer } from '@angular/common';
import {
  Injectable,
  PLATFORM_ID,
  REQUEST_CONTEXT,
  TransferState,
  computed,
  inject,
  signal,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { GIMNASIO_INICIAL, leerPrecarga } from '../ssr/precarga';

/** Datos públicos del gimnasio del dominio (GET /api/gimnasio). */
export interface Gimnasio {
  slug: string;
  nombre: string;
  zonaHoraria: string;
}

/** Usuario conectado (GET /api/sesion/actual). */
export interface Usuario {
  email: string;
  nombre: string;
  gimnasio: string;
  /** Solo para mostrar u ocultar menús: la seguridad real la decide el backend en cada pedido. */
  roles?: string[];
  /** true si es el superadmin que entró con "Entrar a Gym X" desde el panel (ADR-0003 §2). */
  soporte?: boolean;
}

/** Roles que trabajan en el mostrador (ADR-0007 §3). */
const ROLES_DE_PERSONAL = ['ADMINISTRADOR', 'RECEPCION'];

/** 'panel' = el dominio es el del panel de la plataforma (ADR-0003), no el de un gimnasio. */
export type EstadoCarga = 'cargando' | 'listo' | 'gimnasio-desconocido' | 'panel';

/**
 * Resultado de un intento de ingreso. Un "union type": TypeScript obliga a quien lo usa a contemplar
 * todos los casos, y solo el caso 'bloqueado' trae los segundos de espera.
 */
export type ResultadoIngreso =
  { tipo: 'ok' } | { tipo: 'invalido' } | { tipo: 'bloqueado'; segundos: number };

/**
 * Resultado de "Olvidé mi contraseña" (ADR-0008): 'invalido' = el código no es correcto o venció;
 * 'clave-invalida' = la contraseña nueva no cumple el largo (el código sigue sirviendo).
 */
export type ResultadoRestablecer =
  | { tipo: 'ok' }
  | { tipo: 'invalido' }
  | { tipo: 'clave-invalida'; mensaje: string }
  | { tipo: 'bloqueado'; segundos: number };

/** Largo mínimo de la contraseña (igual que el backend, ADR-0008). Solo para avisar antes de enviar. */
export const LARGO_MINIMO_CLAVE = 4;

/**
 * Estado de la sesión del usuario en el gimnasio del dominio.
 *
 * Nunca manda un id de gimnasio: el backend lo deduce del dominio por el que entró el navegador
 * (gym-norte.localhost, power-fit.localhost...). La cookie de sesión es HttpOnly: este código no la
 * ve ni la toca; el navegador la manda solo.
 *
 * Usa signals: cada vez que cambia un valor, Angular redibuja lo que depende de él (Angular 22 no
 * usa zone.js, así que las signals son la forma de avisarle).
 */
@Injectable({ providedIn: 'root' })
export class SesionService {
  private readonly http = inject(HttpClient);

  readonly estado = signal<EstadoCarga>('cargando');
  readonly gimnasio = signal<Gimnasio | null>(null);
  readonly bienvenida = signal('');
  readonly usuario = signal<Usuario | null>(null);
  readonly conectado = computed(() => this.usuario() !== null);
  /** ¿Mostrar el menú de recepción? (el backend igual responde 403 si no corresponde) */
  readonly esPersonal = computed(() =>
    (this.usuario()?.roles ?? []).some((rol) => ROLES_DE_PERSONAL.includes(rol)),
  );
  /** ¿Mostrar "Personal"? Solo el administrador invita al personal (paso 3). */
  readonly esAdministrador = computed(() =>
    (this.usuario()?.roles ?? []).includes('ADMINISTRADOR'),
  );
  /** ¿Mostrar "Fotos de la página"? El diseñador y el superadmin; el administrador del gimnasio no (ADR-0004). */
  readonly esDisenador = computed(() =>
    (this.usuario()?.roles ?? []).some((r) => r === 'DISENADOR' || r === 'SUPERADMIN'),
  );
  /** ¿Mostrar "Ejercicios" y "Rutinas"? El profesor y el administrador (ADR-0012). */
  readonly armaRutinas = computed(() =>
    (this.usuario()?.roles ?? []).some((r) => r === 'PROFESOR' || r === 'ADMINISTRADOR'),
  );
  /** Tiene el rol Profesor (su propia ficha en /mi-perfil). */
  readonly esProfesor = computed(() => (this.usuario()?.roles ?? []).includes('PROFESOR'));
  /** El alumno: ve su rutina, registra series y su progreso (ADR-0012 §4). */
  readonly entrena = computed(() => (this.usuario()?.roles ?? []).includes('ALUMNO'));
  private carga: Promise<void> | null = null;

  private readonly transferencia = inject(TransferState);
  private readonly enElServidor = isPlatformServer(inject(PLATFORM_ID));
  /** true si el gimnasio ya vino resuelto desde el servidor (SSR): no hace falta volver a pedirlo. */
  private precargado = false;

  constructor() {
    if (this.enElServidor) {
      // En el servidor (solo la página pública): los datos los trajo server.ts. Se guardan también en el HTML
      // (TransferState) para que el navegador arranque igual.
      const precarga = leerPrecarga(inject(REQUEST_CONTEXT, { optional: true }));
      if (precarga) {
        this.aplicarPrecarga(precarga.gimnasio, precarga.bienvenida);
        this.transferencia.set(GIMNASIO_INICIAL, {
          gimnasio: precarga.gimnasio,
          bienvenida: precarga.bienvenida,
        });
      }
    } else {
      // En el navegador: si la página vino del servidor, arranca con lo mismo que él dibujó (hidratación).
      const inicial = this.transferencia.get(GIMNASIO_INICIAL, null);
      if (inicial) {
        this.transferencia.remove(GIMNASIO_INICIAL);
        this.aplicarPrecarga(inicial.gimnasio, inicial.bienvenida);
      }
    }
  }

  private aplicarPrecarga(gimnasio: Gimnasio, bienvenida: string): void {
    this.gimnasio.set(gimnasio);
    this.bienvenida.set(bienvenida);
    this.estado.set('listo');
    this.precargado = true;
  }

  /**
   * Espera a que termine la carga inicial. La usan los guards de rutas: si alguien entra directo a
   * /recepcion, hay que saber primero quién es antes de decidir si puede verla.
   */
  esperarCarga(): Promise<void> {
    return this.carga ?? this.iniciar();
  }

  /** Carga el gimnasio del dominio, el token CSRF y, si hay sesión, el usuario (una sola vez). */
  iniciar(): Promise<void> {
    this.carga ??= this.cargar();
    return this.carga;
  }

  private async cargar(): Promise<void> {
    if (this.enElServidor) {
      // El servidor nunca llama a la API: lo que necesita ya se lo dio server.ts, y sin cookies no hay usuario.
      return;
    }
    if (!this.precargado && !(await this.cargarGimnasio())) {
      return;
    }
    // Con o sin SSR, quién es el usuario lo averigua siempre el navegador: es el único que tiene la cookie.
    await this.refrescarCsrf();
    await this.cargarUsuario();
    this.estado.set('listo');
  }

  /** Trae el gimnasio del dominio y su bienvenida. false si el dominio no es de un gimnasio (o es el panel). */
  private async cargarGimnasio(): Promise<boolean> {
    try {
      this.gimnasio.set(await firstValueFrom(this.http.get<Gimnasio>('/api/gimnasio')));
    } catch (error) {
      if (esEstado(error, 404)) {
        this.estado.set('gimnasio-desconocido');
        return false;
      }
      // En el dominio del panel, /api/gimnasio no existe (401). Se confirma preguntando por el panel.
      if (esEstado(error, 401) && (await this.esElPanel())) {
        this.estado.set('panel');
        return false;
      }
      throw error;
    }
    try {
      const respuesta = await firstValueFrom(
        this.http.get<{ mensaje: string }>('/api/gimnasio/bienvenida'),
      );
      this.bienvenida.set(respuesta.mensaje);
    } catch {
      this.bienvenida.set(''); // la bienvenida es decorativa: si falla, se sigue igual
    }
    return true;
  }

  /**
   * 'invalido' si el correo o la clave no son válidos (el backend no dice cuál de los dos);
   * 'bloqueado' si hubo demasiados intentos fallidos (429), con los segundos que indica Retry-After.
   */
  async ingresar(email: string, clave: string): Promise<ResultadoIngreso> {
    try {
      await firstValueFrom(this.http.post<void>('/api/sesion/ingresar', { email, clave }));
    } catch (error) {
      if (esEstado(error, 401) || esEstado(error, 400)) {
        return { tipo: 'invalido' };
      }
      if (error instanceof HttpErrorResponse && error.status === 429) {
        return { tipo: 'bloqueado', segundos: segundosDeEspera(error) };
      }
      throw error;
    }
    await this.alCompletarIngreso();
    return { tipo: 'ok' };
  }

  /**
   * "Olvidé mi contraseña": pide que le manden un código al correo. Devuelve false solo si el correo
   * es inválido: el backend responde lo mismo exista o no, así que acá nunca se sabe si está registrado.
   */
  async solicitarRecuperacion(email: string): Promise<boolean> {
    try {
      await firstValueFrom(this.http.post<unknown>('/api/sesion/clave/olvide', { email }));
      return true;
    } catch (error) {
      if (esEstado(error, 400)) {
        return false;
      }
      throw error;
    }
  }

  /** Con el código del correo, elige una contraseña nueva. Si sale bien, queda adentro. */
  async restablecerClave(
    email: string,
    codigo: string,
    clave: string,
  ): Promise<ResultadoRestablecer> {
    try {
      await firstValueFrom(
        this.http.post<void>('/api/sesion/clave/restablecer', { email, codigo, clave }),
      );
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 400 && error.error?.errores) {
        const mensaje = String(error.error.errores[0] ?? '').replace(/^clave:\s*/, '');
        return { tipo: 'clave-invalida', mensaje };
      }
      if (esEstado(error, 401) || esEstado(error, 400)) {
        return { tipo: 'invalido' };
      }
      if (error instanceof HttpErrorResponse && error.status === 429) {
        return { tipo: 'bloqueado', segundos: segundosDeEspera(error) };
      }
      throw error;
    }
    await this.alCompletarIngreso();
    return { tipo: 'ok' };
  }

  /**
   * Para quien quedó adentro por otro camino (por ejemplo, al aceptar una invitación del personal): renueva el
   * CSRF y carga al usuario, igual que después de ingresar.
   */
  alQuedarAdentro(): Promise<void> {
    return this.alCompletarIngreso();
  }

  /** Al quedar autenticado el backend cambia el token CSRF: hay que pedir el nuevo antes del próximo POST. */
  private async alCompletarIngreso(): Promise<void> {
    await this.refrescarCsrf();
    await this.cargarUsuario();
  }

  async salir(): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/sesion/salir', {}));
    this.usuario.set(null);
    await this.refrescarCsrf(); // al salir también se descarta el token anterior
  }

  /** El CSRF del panel solo responde en el dominio del panel: si contesta, estamos ahí. */
  private async esElPanel(): Promise<boolean> {
    try {
      await firstValueFrom(this.http.get<void>('/api/panel/sesion/csrf'));
      return true;
    } catch {
      return false;
    }
  }

  /** Pide la cookie __Host-XSRF-TOKEN; HttpClient la copia al header X-XSRF-TOKEN en cada POST. */
  private async refrescarCsrf(): Promise<void> {
    await firstValueFrom(this.http.get<void>('/api/sesion/csrf'));
  }

  /**
   * Pregunta quién está conectado. Sin sesión, /api/sesion/actual responde 204 sin cuerpo (llega como null):
   * para un visitante "no hay nadie" es normal, no un error, así que no ensucia la consola (BUG-012).
   * El 401 se sigue tolerando: lo puede responder un filtro de seguridad si la sesión venció en el medio.
   */
  private async cargarUsuario(): Promise<void> {
    try {
      this.usuario.set(
        (await firstValueFrom(this.http.get<Usuario | null>('/api/sesion/actual'))) ?? null,
      );
    } catch (error) {
      if (esEstado(error, 401)) {
        this.usuario.set(null);
        return;
      }
      throw error;
    }
  }
}

/** Lee Retry-After (segundos). Si falta o no es un número, asume 60: mejor esperar de más que de menos. */
function segundosDeEspera(error: HttpErrorResponse): number {
  const valor = Number(error.headers.get('Retry-After'));
  return Number.isFinite(valor) && valor > 0 ? Math.ceil(valor) : 60;
}

function esEstado(error: unknown, estado: number): boolean {
  return error instanceof HttpErrorResponse && error.status === estado;
}
