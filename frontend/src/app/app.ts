import { Component, OnInit, computed, effect, inject, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AvisoDeVersion } from './app-instalable/aviso-de-version';
import { PaginaBienvenida } from './bienvenida/pagina-bienvenida';
import { MarcoInterno } from './marco/marco-interno';
import { MarcoPublico } from './marco/marco-publico';
import { PaginaPanel } from './panel/pagina-panel';
import { SesionService } from './sesion/sesion.service';
import { TemaService } from './tema/tema.service';

export { textoDeEspera } from './sesion/texto-de-espera';

/**
 * Qué marco lleva cada pantalla (ADR-0017):
 * - 'pagina': la página pública ("/"), con su propio encabezado y pie.
 * - 'kiosco': la tablet, a pantalla completa.
 * - 'publico': ingreso y formularios públicos, con el encabezado y el pie de la página.
 * - 'interno': la app por dentro (menú lateral o pestañas).
 */
export type Marco = 'pagina' | 'kiosco' | 'publico' | 'interno';

/** Pantallas públicas aunque haya sesión abierta: siempre con el encabezado de la página. */
const RUTAS_PUBLICAS = [
  '/inscripcion',
  '/inscripcion/confirmar',
  '/postulacion',
  '/postulacion/confirmar',
  '/invitacion',
  '/bienvenida',
  '/soporte',
];
/** Formularios largos (la ficha completa): tarjeta más ancha. */
const RUTAS_ANCHAS = ['/inscripcion', '/invitacion', '/postulacion'];

export function marcoPara(ruta: string, conSesion: boolean): Marco {
  if (ruta === '/') return 'pagina';
  if (ruta === '/kiosco') return 'kiosco';
  if (RUTAS_PUBLICAS.includes(ruta) || !conSesion) return 'publico';
  return 'interno';
}

/**
 * El marco de la app. Es la misma app para todos los gimnasios: el contenido y los colores dependen del dominio.
 * En el dominio del panel de la plataforma (admin.localhost) muestra el panel del superadmin.
 *
 * Los colores del gimnasio se ponen acá como variables CSS (host [style]) y los heredan TODAS las pantallas.
 */
@Component({
  selector: 'app-root',
  imports: [
    RouterOutlet,
    PaginaPanel,
    PaginaBienvenida,
    AvisoDeVersion,
    MarcoPublico,
    MarcoInterno,
  ],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  host: {
    '[style]': 'variables()',
    '[attr.data-modo]': 'modo()',
  },
})
export class App implements OnInit {
  protected readonly sesion = inject(SesionService);
  private readonly tema = inject(TemaService);
  private readonly router = inject(Router);

  /**
   * La ruta actual, sin #ancla ni ?parámetros. Arranca con router.url porque, con hidratación (SSR), la primera
   * navegación termina antes de que exista este componente: si se esperara el próximo NavigationEnd, el primer
   * dibujo no sabría que está en "/" y no coincidiría con el del servidor.
   */
  private readonly ruta = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map((e) => sinAnclaNiParametros(e.urlAfterRedirects)),
    ),
    { initialValue: sinAnclaNiParametros(this.router.url) },
  );
  protected readonly marco = computed(() => marcoPara(this.ruta(), this.sesion.conectado()));
  protected readonly formularioAncho = computed(() => RUTAS_ANCHAS.includes(this.ruta()));
  protected readonly enElIngreso = computed(() => this.ruta() === '/ingresar');
  /** En el panel de la plataforma no hay gimnasio: colores neutros. */
  protected readonly variables = computed(() =>
    this.sesion.estado() === 'panel' ? {} : this.tema.variables(),
  );
  protected readonly modo = computed(() =>
    this.sesion.estado() === 'panel' ? null : this.tema.modo(),
  );
  /** En el panel: ¿es la invitación de un diseñador de la plataforma? (/bienvenida#t=…) */
  protected readonly bienvenidaDelPanel = computed(() => this.ruta() === '/bienvenida');
  /** El que entró desde el panel es un diseñador (solo diseña), no el superadmin (acceso total). */
  protected readonly soporteEsDisenador = computed(
    () => !(this.sesion.usuario()?.roles ?? []).includes('SUPERADMIN'),
  );

  constructor() {
    // La página pública trae su propio tema; el resto de las pantallas lo piden una vez, ya sabiendo el gimnasio.
    effect(() => {
      if (this.sesion.estado() === 'listo' && this.marco() !== 'pagina') {
        untracked(() => void this.tema.asegurar());
      }
    });
  }

  ngOnInit(): void {
    void this.sesion.iniciar();
  }
}

function sinAnclaNiParametros(url: string): string {
  return url.split('#')[0].split('?')[0];
}
