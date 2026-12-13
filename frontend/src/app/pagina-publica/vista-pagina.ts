import { Component, computed, input } from '@angular/core';
import { BarraPublica } from '../marco/barra-publica';
import { PiePublico } from '../marco/pie-publico';
import { modoDe, variablesDelTema } from '../tema/colores';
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
import { PaginaPublica } from './pagina.modelos';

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
    BarraPublica,
    PiePublico,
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
    // Todas las variables del tema (colores, fondo claro u oscuro, contraste): las mismas que usa el resto de la
    // app. Se ponen también acá porque la vista previa del editor muestra un tema que todavía no se guardó.
    '[style]': 'variables()',
    '[attr.data-modo]': 'modo()',
  },
  template: `
    <app-barra-publica
      [nombre]="pagina().gimnasio"
      [logo]="pagina().tema.logo"
      [conSesion]="conSesion()"
    />

    @if (pagina().publicada) {
      @for (bloque of pagina().bloques; track $index) {
        @switch (bloque.tipo) {
          @case ('PORTADA') {
            <app-bloque-portada [bloque]="bloque" />
          }
          @case ('QUIENES_SOMOS') {
            <app-bloque-quienes-somos [bloque]="bloque" [prioritaria]="$index === fotoPrioritaria()" />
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

    <app-pie-publico [nombre]="pagina().gimnasio" />
  `,
})
export class VistaPagina {
  readonly pagina = input.required<PaginaPublica>();
  /** Si ya hay sesión, el botón dice "Mi cuenta" en vez de "Ingresar". */
  readonly conSesion = input(false);

  protected readonly variables = computed(() => variablesDelTema(this.pagina().tema));
  protected readonly modo = computed(() => modoDe(this.pagina().tema));

  /**
   * Índice del bloque "Quiénes somos" que tiene la primera foto de la página, o -1. Esa foto es lo más grande que
   * se ve al abrir (el LCP): no puede esperar como las de abajo (BUG-013). Si antes hay una portada con fotos, la
   * prioridad ya la maneja la portada.
   */
  protected readonly fotoPrioritaria = computed(() => {
    const bloques = this.pagina().bloques;
    for (let i = 0; i < bloques.length; i++) {
      const bloque = bloques[i];
      if (bloque.tipo === 'QUIENES_SOMOS' && bloque.foto) {
        return i;
      }
      if (tieneFotos(bloque)) {
        return -1;
      }
    }
    return -1;
  });
}

/** Si el bloque muestra alguna foto (la que esté más arriba se lleva la prioridad de carga). */
function tieneFotos(bloque: PaginaPublica['bloques'][number]): boolean {
  switch (bloque.tipo) {
    case 'PORTADA':
      return bloque.fotos.length > 0;
    case 'ACTIVIDADES':
    case 'PROFESORES':
      return bloque.items.some((item) => !!item.foto);
    case 'GALERIA':
      return bloque.fotos.length > 0;
    default:
      return false;
  }
}
