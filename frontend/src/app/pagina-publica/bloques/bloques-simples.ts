import { Component, computed, input } from '@angular/core';
import {
  Actividades,
  Contacto,
  Galeria,
  Horarios,
  Planes,
  Profesores,
  QuienesSomos,
  srcsetFoto,
  urlFoto,
} from '../pagina.modelos';

/*
 * Los bloques de contenido de la página (ADR-0009). Cada uno es un componente chico que solo sabe mostrar sus datos:
 * no pide nada al servidor. Así el mismo bloque sirve para la página pública y para la vista previa del editor.
 * Todo el texto se muestra con {{ }}: Angular lo escapa, así que un "<script>" se ve como texto y nunca se ejecuta.
 */

@Component({
  selector: 'app-bloque-quienes-somos',
  template: `
    <section class="bloque">
      <h2>{{ bloque().titulo || 'Quiénes somos' }}</h2>
      <div class="dos-columnas">
        <p class="texto-largo">{{ bloque().texto }}</p>
        @if (bloque().foto; as foto) {
          <!--
            width/height: el navegador reserva el lugar (4:3) antes de bajar la foto, así la página no "salta" (CLS).
            Si es la primera foto de la página, es lo más grande que se ve al abrirla (LCP): se pide enseguida y
            con prioridad, en vez de esperar como las de abajo (BUG-013).
          -->
          <img
            [src]="url(foto)"
            [attr.srcset]="srcset(foto)"
            sizes="(min-width: 800px) 50vw, 100vw"
            width="800"
            height="600"
            [attr.loading]="prioritaria() ? 'eager' : 'lazy'"
            [attr.fetchpriority]="prioritaria() ? 'high' : null"
            alt=""
          />
        }
      </div>
    </section>
  `,
})
export class BloqueQuienesSomos {
  readonly bloque = input.required<QuienesSomos>();
  /** true si esta es la primera foto de la página (la portada no tiene fotos): se carga sin esperar. */
  readonly prioritaria = input(false);
  protected readonly url = (id: string) => urlFoto(id);
  protected readonly srcset = srcsetFoto;
}

@Component({
  selector: 'app-bloque-actividades',
  template: `
    <section class="bloque">
      <h2>{{ bloque().titulo || 'Actividades' }}</h2>
      <div class="tarjetas">
        @for (a of bloque().items; track $index) {
          <article class="tarjeta-pagina">
            @if (a.foto) {
              <img [src]="url(a.foto)" loading="lazy" alt="" />
            }
            <h3>{{ a.nombre }}</h3>
            @if (a.descripcion) {
              <p>{{ a.descripcion }}</p>
            }
          </article>
        }
      </div>
    </section>
  `,
})
export class BloqueActividades {
  readonly bloque = input.required<Actividades>();
  protected readonly url = (id: string) => urlFoto(id);
}

@Component({
  selector: 'app-bloque-horarios',
  template: `
    <section class="bloque">
      <h2>{{ bloque().titulo || 'Horarios' }}</h2>
      <dl class="horarios">
        @for (f of bloque().filas; track $index) {
          <dt>{{ f.dias }}</dt>
          <dd>{{ f.horario }}</dd>
        }
      </dl>
    </section>
  `,
})
export class BloqueHorarios {
  readonly bloque = input.required<Horarios>();
}

@Component({
  selector: 'app-bloque-planes',
  template: `
    <section class="bloque">
      <h2>{{ bloque().titulo || 'Planes y precios' }}</h2>
      <div class="tarjetas">
        @for (p of bloque().items; track $index) {
          <article class="tarjeta-pagina plan">
            <h3>{{ p.nombre }}</h3>
            <p class="precio">{{ p.precio }}</p>
            @if (p.incluye) {
              <p>{{ p.incluye }}</p>
            }
          </article>
        }
      </div>
    </section>
  `,
})
export class BloquePlanes {
  readonly bloque = input.required<Planes>();
}

@Component({
  selector: 'app-bloque-profesores',
  template: `
    <section class="bloque">
      <h2>{{ bloque().titulo || 'Profesores' }}</h2>
      <div class="tarjetas">
        @for (p of bloque().items; track $index) {
          <article class="tarjeta-pagina profesor">
            @if (p.foto) {
              <img [src]="url(p.foto)" loading="lazy" alt="" />
            }
            <h3>{{ p.nombre }}</h3>
            @if (p.especialidad) {
              <p>{{ p.especialidad }}</p>
            }
          </article>
        }
      </div>
    </section>
  `,
})
export class BloqueProfesores {
  readonly bloque = input.required<Profesores>();
  protected readonly url = (id: string) => urlFoto(id, '320');
}

@Component({
  selector: 'app-bloque-galeria',
  template: `
    <section class="bloque">
      <h2>{{ bloque().titulo || 'Galería' }}</h2>
      <div class="galeria">
        @for (foto of bloque().fotos; track foto) {
          <img
            [src]="url(foto)"
            [attr.srcset]="srcset(foto)"
            sizes="(min-width: 800px) 33vw, 50vw"
            loading="lazy"
            alt=""
          />
        }
      </div>
    </section>
  `,
})
export class BloqueGaleria {
  readonly bloque = input.required<Galeria>();
  protected readonly url = (id: string) => urlFoto(id);
  protected readonly srcset = srcsetFoto;
}

/**
 * Contacto. Los enlaces los arma la página con el número y el usuario (nunca una URL que escribió alguien):
 * WhatsApp → wa.me/<número>, Instagram → instagram.com/<usuario>, mapa → búsqueda de la dirección.
 */
@Component({
  selector: 'app-bloque-contacto',
  template: `
    <section class="bloque" id="contacto">
      <h2>{{ bloque().titulo || 'Contacto' }}</h2>
      <ul class="contacto">
        @if (bloque().direccion; as direccion) {
          <li>
            <a [href]="mapa()" target="_blank" rel="noopener noreferrer">📍 {{ direccion }}</a>
          </li>
        }
        @if (whatsapp(); as enlace) {
          <li><a [href]="enlace" target="_blank" rel="noopener noreferrer">💬 WhatsApp</a></li>
        }
        @if (bloque().instagram; as usuario) {
          <li>
            <a [href]="'https://instagram.com/' + usuario" target="_blank" rel="noopener noreferrer"
              >📷 &#64;{{ usuario }}</a
            >
          </li>
        }
        @if (bloque().horarioAtencion; as horario) {
          <li>🕒 {{ horario }}</li>
        }
      </ul>
    </section>
  `,
})
export class BloqueContacto {
  readonly bloque = input.required<Contacto>();
  protected readonly mapa = computed(
    () =>
      'https://www.google.com/maps/search/?api=1&query=' +
      encodeURIComponent(this.bloque().direccion ?? ''),
  );
  protected readonly whatsapp = computed(() => {
    const numero = (this.bloque().whatsapp ?? '').replace(/\D/g, '');
    return numero ? 'https://wa.me/' + numero : null;
  });
}
