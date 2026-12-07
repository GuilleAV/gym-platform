import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { SesionService } from '../sesion/sesion.service';
import { TemaService } from '../tema/tema.service';
import { BarraPublica } from './barra-publica';
import { PiePublico } from './pie-publico';

/**
 * El marco de las pantallas públicas que no son la página (ingreso, inscripción, postulación, invitación) (ADR-0017):
 * el encabezado y el pie de la página del gimnasio, y en el medio una franja del color del gimnasio con el
 * formulario en una tarjeta. Mismo diseño para todos los gimnasios; lo que cambia son sus colores y su logo.
 */
@Component({
  selector: 'app-marco-publico',
  imports: [BarraPublica, PiePublico],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'marco-publico' },
  template: `
    <app-barra-publica
      [nombre]="sesion.gimnasio()?.nombre ?? ''"
      [logo]="tema.logo()"
      [conSesion]="sesion.conectado()"
      [mostrarIngresar]="mostrarIngresar()"
    />
    <main class="escenario">
      <div class="franja" aria-hidden="true"></div>
      <div class="contenido-publico" [class.ancho]="ancho()">
        @if (sesion.bienvenida() && mostrarBienvenida()) {
          <p class="bienvenida-publica">{{ sesion.bienvenida() }}</p>
        }
        <ng-content />
      </div>
    </main>
    <app-pie-publico [nombre]="sesion.gimnasio()?.nombre ?? ''" />
  `,
})
export class MarcoPublico {
  protected readonly sesion = inject(SesionService);
  protected readonly tema = inject(TemaService);
  readonly mostrarIngresar = input(true);
  readonly mostrarBienvenida = input(false);
  /** Formularios largos (inscripción con la ficha): una tarjeta más ancha. */
  readonly ancho = input(false);
}
