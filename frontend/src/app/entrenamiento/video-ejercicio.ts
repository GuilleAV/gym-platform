import { Component, computed, inject, input, signal } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { incrustable } from './enlace-de-video';

/**
 * El video de un ejercicio, dentro de la app (RUT-04).
 *
 * - No carga nada hasta que el alumno toca "Ver video": un iframe de YouTube pesa ~1 MB y en el gimnasio el 4G no
 *   siempre ayuda. Con 6 ejercicios serían 6 MB sin que nadie los mire.
 * - Usa youtube-nocookie / Vimeo dnt=1 (sin cookies de seguimiento hasta reproducir).
 * - Angular bloquea por defecto cualquier URL en un iframe (protección contra XSS). Acá se marca como confiable
 *   SOLO la dirección que arma `incrustable()`, nunca el texto tal cual lo pegó alguien.
 */
@Component({
  selector: 'app-video-ejercicio',
  styles: `
    .marco {
      position: relative;
      aspect-ratio: 16 / 9;
      width: 100%;
      max-width: 560px;
      margin: 0.5rem 0;
    }
    iframe {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      border: 0;
      border-radius: 8px;
    }
  `,
  template: `
    @if (seguro(); as url) {
      @if (abierto()) {
        <div class="marco">
          <iframe
            [src]="url"
            [title]="'Video: ' + titulo()"
            loading="lazy"
            allow="accelerometer; encrypted-media; gyroscope; picture-in-picture; fullscreen"
            referrerpolicy="strict-origin-when-cross-origin"
          ></iframe>
        </div>
        <button type="button" class="secundaria" (click)="abierto.set(false)">Ocultar video</button>
      } @else {
        <button type="button" class="secundaria" (click)="abierto.set(true)">▶ Ver video</button>
      }
    } @else if (enlace()) {
      <a [href]="enlace()" target="_blank" rel="noopener noreferrer">Ver video</a>
    }
  `,
})
export class VideoEjercicio {
  readonly enlace = input<string | null>(null);
  readonly titulo = input('');

  private readonly sanitizador = inject(DomSanitizer);
  protected readonly abierto = signal(false);
  protected readonly seguro = computed<SafeResourceUrl | null>(() => {
    const url = incrustable(this.enlace());
    return url ? this.sanitizador.bypassSecurityTrustResourceUrl(url) : null;
  });
}
