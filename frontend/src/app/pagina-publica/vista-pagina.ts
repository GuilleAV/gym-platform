import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BloquePortada } from './bloques/bloque-portada';
import {
  BloqueActividades,
  BloqueContacto,
  BloqueGaleria,
  BloqueHorarios,
  BloquePlanes,
  BloqueProfesores,
  BloqueQuienesSomos,
} from './bloques/bloques-simples';
import { PaginaPublica, textoSobre, urlFoto } from './pagina.modelos';

/**
 * Dibuja una página (ADR-0009): el encabezado con el logo, los bloques en orden y el pie. No pide nada al servidor:
 * recibe la página armada. Así la usan la página pública y, en el paso 5C, la vista previa del editor.
 *
 * Los colores del tema llegan como variables CSS (--color-principal…) que heredan todos los bloques: cambiar los
 * colores de un gimnasio no toca ni una línea de los bloques.
 */
@Component({
  selector: 'app-vista-pagina',
  imports: [
    RouterLink,
    BloquePortada,
    BloqueQuienesSomos,
    BloqueActividades,
    BloqueHorarios,
    BloquePlanes,
    BloqueProfesores,
    BloqueGaleria,
    BloqueContacto,
  ],
  host: {
    class: 'pagina-publica',
    '[style.--color-principal]': 'pagina().tema.colorPrincipal',
    '[style.--color-secundario]': 'pagina().tema.colorSecundario',
    '[style.--texto-sobre-principal]': 'textoPrincipal()',
    '[style.--texto-sobre-secundario]': 'textoSecundario()',
  },
  template: `
    <header class="barra">
      <span class="marca">
        @if (pagina().tema.logo; as logo) {
          <img [src]="logo320(logo)" alt="" class="logo" />
        }
        <strong>{{ pagina().gimnasio }}</strong>
      </span>
      <a routerLink="/ingresar" class="boton-ingresar">{{ textoIngresar() }}</a>
    </header>

    @if (pagina().publicada) {
      @for (bloque of pagina().bloques; track $index) {
        @switch (bloque.tipo) {
          @case ('PORTADA') {
            <app-bloque-portada [bloque]="bloque" />
          }
          @case ('QUIENES_SOMOS') {
            <app-bloque-quienes-somos [bloque]="bloque" />
          }
          @case ('ACTIVIDADES') {
            <app-bloque-actividades [bloque]="bloque" />
          }
          @case ('HORARIOS') {
            <app-bloque-horarios [bloque]="bloque" />
          }
          @case ('PLANES') {
            <app-bloque-planes [bloque]="bloque" />
          }
          @case ('PROFESORES') {
            <app-bloque-profesores [bloque]="bloque" />
          }
          @case ('GALERIA') {
            <app-bloque-galeria [bloque]="bloque" />
          }
          @case ('CONTACTO') {
            <app-bloque-contacto [bloque]="bloque" />
          }
        }
      }
    } @else {
      <!-- Todavía no publicó nada: una portada mínima armada sola (ADR-0009, respuesta 3 del dueño). -->
      <app-bloque-portada
        [bloque]="{
          tipo: 'PORTADA',
          visible: true,
          titulo: pagina().gimnasio,
          textoBoton: 'Ingresar',
          fotos: [],
        }"
        enlaceBoton="/ingresar"
      />
    }

    <footer class="pie">
      <span>© {{ pagina().gimnasio }}</span>
      · <a routerLink="/postulacion">¿Sos profe? Trabajá con nosotros</a>
    </footer>
  `,
})
export class VistaPagina {
  readonly pagina = input.required<PaginaPublica>();
  /** Si ya hay sesión, el botón dice "Mi cuenta" en vez de "Ingresar". */
  readonly conSesion = input(false);

  protected readonly textoPrincipal = computed(() => textoSobre(this.pagina().tema.colorPrincipal));
  protected readonly textoSecundario = computed(() =>
    textoSobre(this.pagina().tema.colorSecundario),
  );
  protected readonly textoIngresar = computed(() => (this.conSesion() ? 'Mi cuenta' : 'Ingresar'));
  protected readonly logo320 = (id: string) => urlFoto(id, '320');
}
