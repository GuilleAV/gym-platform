import { HttpClient } from '@angular/common/http';
import { isPlatformServer } from '@angular/common';
import {
  Injectable,
  PLATFORM_ID,
  REQUEST_CONTEXT,
  TransferState,
  computed,
  inject,
  makeStateKey,
  signal,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import type { PaginaPublica, Tema } from '../pagina-publica/pagina.modelos';
import { leerPrecarga } from '../ssr/precarga';
import { TEMA_NEUTRO, modoDe, variablesDelTema } from './colores';

const TEMA_INICIAL = makeStateKey<Tema>('gym.tema');
/** Clave del último tema visto. localStorage es de cada dominio: el de Gym Norte nunca ve el de DARE. */
const CLAVE_GUARDADA = 'gym.tema';

/**
 * El tema (logo, colores, modo) del gimnasio del dominio, para todas las pantallas (ADR-0017).
 *
 * De dónde sale, en orden:
 * 1. En el servidor (SSR de la página pública): de la precarga, y viaja dentro del HTML (TransferState). Así el
 *    primer dibujo ya tiene los colores del gimnasio, sin "parpadeo" azul.
 * 2. En el navegador, mientras llega el real: el último que se vio en este dominio (localStorage).
 * 3. Después, el real: GET /api/pagina (la misma respuesta pública que ya cachea el backend).
 *
 * Nunca se manda un id de gimnasio: el backend lo deduce del dominio, como siempre.
 */
@Injectable({ providedIn: 'root' })
export class TemaService {
  private readonly http = inject(HttpClient);
  private readonly transferencia = inject(TransferState);
  private readonly enElServidor = isPlatformServer(inject(PLATFORM_ID));
  private pedido: Promise<void> | null = null;

  readonly tema = signal<Tema>(TEMA_NEUTRO);
  /** false mientras se usa el neutro (todavía no se sabe el del gimnasio). */
  readonly conocido = signal(false);
  readonly variables = computed(() => variablesDelTema(this.tema()));
  readonly modo = computed(() => modoDe(this.tema()));
  readonly logo = computed(() => this.tema().logo);

  constructor() {
    if (this.enElServidor) {
      const tema = leerPrecarga(inject(REQUEST_CONTEXT, { optional: true }))?.pagina?.tema;
      if (tema) {
        this.transferencia.set(TEMA_INICIAL, tema);
        this.aplicar(tema, false);
      }
      return;
    }
    const inicial = this.transferencia.get(TEMA_INICIAL, null);
    if (inicial) {
      this.transferencia.remove(TEMA_INICIAL);
      this.aplicar(inicial, true);
      return;
    }
    const guardado = leerGuardado();
    if (guardado) {
      this.aplicar(guardado, false);
    }
  }

  /** Usa el tema de una página ya cargada (la pública lo trae completo): no hace falta pedirlo otra vez. */
  usar(pagina: Pick<PaginaPublica, 'tema'>): void {
    this.aplicar(pagina.tema, true);
    this.pedido ??= Promise.resolve();
  }

  /** Trae el tema del gimnasio una sola vez por visita. Si falla, sigue el que había: es decorativo. */
  asegurar(): Promise<void> {
    if (this.enElServidor) {
      return Promise.resolve();
    }
    this.pedido ??= firstValueFrom(this.http.get<PaginaPublica>('/api/pagina'))
      .then((pagina) => this.aplicar(pagina.tema, true))
      .catch(() => undefined);
    return this.pedido;
  }

  private aplicar(tema: Tema, guardar: boolean): void {
    this.tema.set(tema);
    this.conocido.set(true);
    if (guardar && !this.enElServidor) {
      try {
        localStorage.setItem(CLAVE_GUARDADA, JSON.stringify(tema));
      } catch {
        // modo privado o sin espacio: no pasa nada, la próxima vez se pide
      }
    }
  }
}

function leerGuardado(): Tema | null {
  try {
    const crudo = localStorage.getItem(CLAVE_GUARDADA);
    const tema = crudo ? (JSON.parse(crudo) as Partial<Tema>) : null;
    // Se valida la forma: lo guardado pudo quedar de una versión vieja de la app.
    return tema &&
      typeof tema.colorPrincipal === 'string' &&
      typeof tema.colorSecundario === 'string'
      ? {
          logo: typeof tema.logo === 'string' ? tema.logo : null,
          colorPrincipal: tema.colorPrincipal,
          colorSecundario: tema.colorSecundario,
          modo: tema.modo === 'OSCURO' ? 'OSCURO' : 'CLARO',
        }
      : null;
  } catch {
    return null;
  }
}
