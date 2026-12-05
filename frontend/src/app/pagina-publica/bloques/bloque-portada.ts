import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Portada, srcsetFoto, urlFoto } from '../pagina.modelos';

/**
 * Portada: título, frase, botón y hasta 5 fotos. Con varias fotos es un carrusel que se desliza con el dedo
 * (CSS scroll-snap): sin temporizadores ni JavaScript, así funciona igual cuando la página se arma en el servidor.
 */
@Component({
  selector: 'app-bloque-portada',
  imports: [RouterLink],
  template: `
    <section class="portada" [class.sin-fotos]="bloque().fotos.length === 0">
      @if (bloque().fotos.length > 0) {
        <div class="carrusel" aria-label="Fotos del gimnasio">
          @for (foto of bloque().fotos; track foto; let primera = $first) {
            <img
              [src]="url(foto)"
              [attr.srcset]="srcset(foto)"
              sizes="100vw"
              [attr.loading]="primera ? 'eager' : 'lazy'"
              [attr.fetchpriority]="primera ? 'high' : null"
              alt=""
            />
          }
        </div>
      }
      <div class="texto">
        <h1>{{ bloque().titulo }}</h1>
        @if (bloque().frase) {
          <p>{{ bloque().frase }}</p>
        }
        @if (bloque().textoBoton) {
          <a class="boton-principal" [routerLink]="enlaceBoton()">{{ bloque().textoBoton }}</a>
        }
      </div>
    </section>
  `,
  styles: `
    .portada {
      position: relative;
      min-height: 60vh;
      display: grid;
      align-items: end;
      color: #fff;
      background: var(--color-principal);
    }
    .sin-fotos {
      min-height: 40vh;
      color: var(--texto-sobre-principal);
    }
    .carrusel {
      position: absolute;
      inset: 0;
      display: flex;
      overflow-x: auto;
      scroll-snap-type: x mandatory;
    }
    .carrusel img {
      flex: 0 0 100%;
      width: 100%;
      height: 100%;
      object-fit: cover;
      scroll-snap-align: start;
    }
    .texto {
      position: relative;
      padding: 2rem 1.25rem;
      background: linear-gradient(transparent, rgba(0, 0, 0, 0.65));
      pointer-events: none;
    }
    .sin-fotos .texto {
      background: none;
    }
    .texto a {
      pointer-events: auto;
    }
    h1 {
      margin: 0 0 0.5rem;
      font-size: clamp(2rem, 6vw, 3.5rem);
    }
    p {
      margin: 0 0 1.25rem;
      font-size: 1.15rem;
    }
  `,
})
export class BloquePortada {
  readonly bloque = input.required<Portada>();
  /** A dónde lleva el botón: al formulario de inscripción (ADR-0010). La portada mínima lo cambia por /ingresar. */
  readonly enlaceBoton = input('/inscripcion');
  protected readonly url = (id: string) => urlFoto(id, '1600');
  protected readonly srcset = srcsetFoto;
}
