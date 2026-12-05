import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SesionService } from '../sesion/sesion.service';
import { PaginaPublica as Pagina } from './pagina.modelos';
import { PaginaPublicaService } from './pagina-publica.service';
import { VistaPagina } from './vista-pagina';

/** La raíz del dominio de cada gimnasio: su página pública (ADR-0009). El ingreso está en /ingresar. */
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

  protected readonly pagina = signal<Pagina | null>(null);
  protected readonly error = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      this.pagina.set(await this.servicio.cargar());
    } catch {
      this.error.set(true);
    }
  }
}
