import { Component, OnInit, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AvisoDeVersion } from './app-instalable/aviso-de-version';
import { PaginaBienvenida } from './bienvenida/pagina-bienvenida';
import { PaginaPanel } from './panel/pagina-panel';
import { SesionService } from './sesion/sesion.service';

export { textoDeEspera } from './sesion/texto-de-espera';

/**
 * El marco de la app: nombre y bienvenida del gimnasio y, debajo, la página de la ruta actual.
 * Es la misma app para todos los gimnasios: el contenido depende del dominio. En el dominio del panel de la
 * plataforma (admin.localhost) muestra el panel del superadmin.
 *
 * La página pública (/) va a lo ancho y con su propio encabezado; el resto de las pantallas, en la columna angosta
 * con el nombre del gimnasio arriba.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, PaginaPanel, PaginaBienvenida, AvisoDeVersion],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App implements OnInit {
  protected readonly sesion = inject(SesionService);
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
  /** ¿Estamos en la página pública? (la ruta "/") */
  /** La página pública y el kiosco van a lo ancho, con su propio encabezado (ADR-0009, ADR-0016). */
  protected readonly enLaPaginaPublica = computed(
    () => this.ruta() === '/' || this.ruta() === '/kiosco',
  );
  /** En el panel: ¿es la invitación de un diseñador de la plataforma? (/bienvenida#t=…) */
  protected readonly bienvenidaDelPanel = computed(() => this.ruta() === '/bienvenida');
  /** El que entró desde el panel es un diseñador (solo diseña), no el superadmin (acceso total). */
  protected readonly soporteEsDisenador = computed(
    () => !(this.sesion.usuario()?.roles ?? []).includes('SUPERADMIN'),
  );

  ngOnInit(): void {
    void this.sesion.iniciar();
  }
}

function sinAnclaNiParametros(url: string): string {
  return url.split('#')[0].split('?')[0];
}
