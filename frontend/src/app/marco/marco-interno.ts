import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { filter } from 'rxjs';
import { urlFoto } from '../pagina-publica/pagina.modelos';
import { SesionService } from '../sesion/sesion.service';
import { TemaService } from '../tema/tema.service';
import { Icono } from '../ui/icono';
import { INICIO, menuPara, pestanasPara, rolPrincipal } from './menu';

/**
 * El marco de la app por dentro (ADR-0017), una vez que la persona ingresó:
 * - En la compu: menú lateral fijo con el logo del gimnasio arriba y la persona abajo.
 * - En el celular: barra arriba con el logo y un botón que abre el mismo menú.
 * - Si solo entrena (alumno): pestañas abajo, como cualquier app del celular (se usan con el pulgar).
 *
 * El menú sale de los roles (menuPara): nadie ve opciones que no puede usar.
 */
@Component({
  selector: 'app-marco-interno',
  imports: [RouterLink, RouterLinkActive, Icono],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'marco-interno',
    '[class.con-pestanas]': 'pestanas().length > 0',
    '[class.menu-abierto]': 'abierto()',
  },
  template: `
    <header class="barra-app">
      <a routerLink="/ingresar" class="marca-app">
        @if (logo(); as src) {
          <img [src]="src" alt="" class="logo-app" width="36" height="36" />
        }
        <span class="nombre-app">{{ sesion.gimnasio()?.nombre }}</span>
      </a>
      @if (pestanas().length === 0) {
        <button
          type="button"
          class="boton-icono"
          (click)="abierto.set(!abierto())"
          [attr.aria-expanded]="abierto()"
          aria-controls="menu-app"
        >
          <app-icono [nombre]="abierto() ? 'cerrar' : 'menu'" />
          <span class="solo-lectores">Menú</span>
        </button>
      } @else {
        <button type="button" class="boton-icono" (click)="salir()">
          <app-icono nombre="salir" />
          <span class="solo-lectores">Cerrar sesión</span>
        </button>
      }
    </header>

    <nav id="menu-app" class="menu-app" aria-label="Menú principal">
      <a routerLink="/ingresar" class="marca-app en-menu">
        @if (logo(); as src) {
          <img [src]="src" alt="" class="logo-app" width="40" height="40" />
        }
        <span class="nombre-app">{{ sesion.gimnasio()?.nombre }}</span>
      </a>
      <a
        [routerLink]="inicio.ruta"
        routerLinkActive="activa"
        [routerLinkActiveOptions]="{ exact: true }"
        class="opcion"
      >
        <app-icono [nombre]="inicio.icono" /> {{ inicio.texto }}
      </a>
      @for (grupo of grupos(); track grupo.titulo) {
        <p class="titulo-grupo">{{ grupo.titulo }}</p>
        @for (op of grupo.opciones; track op.ruta) {
          <a [routerLink]="op.ruta" routerLinkActive="activa" class="opcion">
            <app-icono [nombre]="op.icono" /> {{ op.texto }}
          </a>
        }
      }
      <a routerLink="/" class="opcion ver-pagina"><app-icono nombre="ver" /> Ver la página</a>
      <div class="persona">
        <span class="avatar" aria-hidden="true">{{ iniciales() }}</span>
        <span class="persona-datos">
          <strong>{{ sesion.usuario()?.nombre }}</strong>
          <small>{{ rol() }}</small>
        </span>
        <button type="button" class="boton-icono" (click)="salir()" title="Cerrar sesión">
          <app-icono nombre="salir" />
          <span class="solo-lectores">Cerrar sesión</span>
        </button>
      </div>
    </nav>
    <!-- En el celular, tocar afuera del menú lo cierra. -->
    <div class="velo" aria-hidden="true" (click)="abierto.set(false)"></div>

    <main class="area">
      <ng-content />
    </main>

    @if (pestanas().length) {
      <nav class="pestanas" aria-label="Accesos rápidos">
        @for (p of pestanas(); track p.ruta) {
          <a
            [routerLink]="p.ruta"
            routerLinkActive="activa"
            [routerLinkActiveOptions]="{ exact: p.ruta === '/ingresar' }"
          >
            <app-icono [nombre]="p.icono" />
            <span>{{ p.texto }}</span>
          </a>
        }
      </nav>
    }
  `,
})
export class MarcoInterno {
  protected readonly sesion = inject(SesionService);
  private readonly tema = inject(TemaService);
  private readonly router = inject(Router);

  protected readonly inicio = INICIO;
  protected readonly abierto = signal(false);
  private readonly roles = computed(() => this.sesion.usuario()?.roles ?? []);
  protected readonly grupos = computed(() => menuPara(this.roles()));
  protected readonly pestanas = computed(() => pestanasPara(this.roles()));
  protected readonly rol = computed(() => rolPrincipal(this.roles()));
  protected readonly logo = computed(() => {
    const id = this.tema.logo();
    return id ? urlFoto(id, '320') : null;
  });
  protected readonly iniciales = computed(() =>
    (this.sesion.usuario()?.nombre ?? '')
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((p) => p[0]!.toUpperCase())
      .join(''),
  );

  constructor() {
    // En el celular, al elegir una opción el menú se cierra solo.
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => this.abierto.set(false));
  }

  protected async salir(): Promise<void> {
    await this.sesion.salir();
    await this.router.navigateByUrl('/ingresar');
  }
}
