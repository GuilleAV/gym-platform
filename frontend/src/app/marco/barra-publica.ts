import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { urlFoto } from '../pagina-publica/pagina.modelos';

/**
 * El encabezado público del gimnasio: logo, nombre y "Ingresar" (ADR-0017). Es el MISMO en la página pública y en
 * los formularios (ingreso, inscripción, postulación): el visitante siente que nunca salió del sitio del gimnasio.
 */
@Component({
  selector: 'app-barra-publica',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="barra">
      <a routerLink="/" class="marca" [attr.aria-label]="'Ir a la página de ' + nombre()">
        @if (logo(); as id) {
          <img [src]="logo320(id)" alt="" class="logo" width="40" height="40" />
        }
        <span class="nombre">{{ nombre() }}</span>
      </a>
      @if (mostrarIngresar()) {
        <a routerLink="/ingresar" class="boton-ingresar">{{ textoIngresar() }}</a>
      }
    </header>
  `,
})
export class BarraPublica {
  readonly nombre = input.required<string>();
  readonly logo = input<string | null>(null);
  readonly conSesion = input(false);
  /** En la propia pantalla de ingreso no tiene sentido el botón "Ingresar". */
  readonly mostrarIngresar = input(true);

  protected readonly textoIngresar = computed(() => (this.conSesion() ? 'Mi cuenta' : 'Ingresar'));
  protected readonly logo320 = (id: string) => urlFoto(id, '320');
}
