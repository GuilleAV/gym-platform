import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SesionService } from '../sesion/sesion.service';
import { EtiquetasCompartir, etiquetasDe } from './etiquetas-compartir';
import { PaginaPublica as Pagina } from './pagina.modelos';
import { PaginaPublicaService } from './pagina-publica.service';
import { TemaService } from '../tema/tema.service';
import { VistaPagina } from './vista-pagina';

/**
 * La raíz del dominio de cada gimnasio: su página pública (ADR-0009). El ingreso está en /ingresar.
 *
 * Es la única pantalla que se arma en el servidor (SSR, paso 5D-2): así Google y WhatsApp la ven completa, con
 * su foto y su descripción. Si vino del servidor, el navegador la retoma tal cual (hidratación) sin pedirla de
 * nuevo; si no (por ejemplo, el backend no respondió a tiempo), la pide como siempre.
 */
@Component({
  selector: 'app-pagina-publica',
  imports: [VistaPagina, RouterLink],
  template: `
    @if (pagina(); as p) {
      <app-vista-pagina [pagina]="p" [conSesion]="!!sesion.usuario()" />
    } @else if (error()) {
      <main class="contenedor">
        <p class="secundario">No se pudo cargar la página.</p>
        <a routerLink="/ingresar">Ir a ingresar</a>
      </main>
    }
  `,
})
export class PaginaPublica implements OnInit {
  protected readonly sesion = inject(SesionService);
  private readonly servicio = inject(PaginaPublicaService);
  private readonly etiquetas = inject(EtiquetasCompartir);
  private readonly tema = inject(TemaService);

  protected readonly pagina = signal<Pagina | null>(this.servicio.precargada());
  protected readonly error = signal(false);

  async ngOnInit(): Promise<void> {
    if (this.pagina()) {
      this.ponerEtiquetas();
      return;
    }
    if (this.servicio.enElServidor) {
      return; // sin precarga, el servidor manda la página vacía y el navegador hace el resto
    }
    try {
      this.pagina.set(await this.servicio.cargar());
      this.ponerEtiquetas();
    } catch {
      this.error.set(true);
    }
  }

  private ponerEtiquetas(): void {
    // Que el resto de la app (ingresar, formularios) use ya estos colores, sin volver a pedirlos.
    this.tema.usar(this.pagina()!);
    this.etiquetas.aplicar(
      etiquetasDe(this.pagina()!, this.sesion.bienvenida(), this.servicio.origen()),
    );
  }
}
