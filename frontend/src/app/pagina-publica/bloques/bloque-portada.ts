import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { DOCUMENT } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Portada, srcsetFoto, urlFoto } from '../pagina.modelos';

/** Cuánto queda cada foto según la velocidad que eligió el gimnasio (ADR-0017). */
export const DURACION_MS = { LENTA: 9000, NORMAL: 6000, RAPIDA: 4000 } as const;

/**
 * Portada: título, frase, botón y hasta 5 fotos que pasan solas (ADR-0017).
 *
 * Cómo pasan lo elige cada gimnasio en el editor (opciones cerradas): automático o manual, fundido con zoom lento o
 * deslizar, y la velocidad. Lo que NO se elige, porque son reglas de accesibilidad y de batería:
 * - Se pausa al pasar el mouse, al tocar o al navegar con el teclado, y con el botón de pausa.
 * - No se mueve sola si la persona pidió "reducir movimiento" en su sistema.
 * - Se frena cuando la pestaña no está a la vista (no gasta batería en algo que nadie ve).
 *
 * El servidor (SSR) arma la portada con la PRIMERA foto sola y sin temporizadores: Google y WhatsApp la ven completa,
 * y el movimiento empieza recién en el navegador. Las demás fotos se bajan de a una, justo antes de que les toque.
 */
@Component({
  selector: 'app-bloque-portada',
  imports: [RouterLink],
  host: {
    '(pointerenter)': 'conMouse($event, true)',
    '(pointerleave)': 'conMouse($event, false)',
    '(focusin)': 'enfocado.set(true)',
    '(focusout)': 'enfocado.set(false)',
  },
  template: `
    <section
      class="portada"
      [class.sin-fotos]="cantidad() === 0"
      [class.deslizar]="efecto() === 'DESLIZAR'"
      [style.--duracion.ms]="duracion()"
      aria-roledescription="carrusel"
      [attr.aria-label]="cantidad() > 1 ? 'Fotos del gimnasio' : null"
    >
      @if (cantidad() > 0) {
        @if (efecto() === 'DESLIZAR') {
          <div class="tira" #tira (scroll)="alDeslizar()">
            @for (foto of bloque().fotos; track foto; let i = $index) {
              <img
                [src]="url(foto)"
                [attr.srcset]="srcset(foto)"
                sizes="100vw"
                [attr.loading]="i === 0 ? 'eager' : 'lazy'"
                [attr.fetchpriority]="i === 0 ? 'high' : null"
                alt=""
              />
            }
          </div>
        } @else {
          <div
            class="fundido"
            (touchstart)="empezarToque($event)"
            (touchend)="terminarToque($event)"
          >
            @for (foto of bloque().fotos; track foto; let i = $index) {
              @if (i === 0 || debeCargar(i)) {
                <img
                  [class.activa]="i === actual()"
                  [src]="url(foto)"
                  [attr.srcset]="srcset(foto)"
                  sizes="100vw"
                  [attr.loading]="i === 0 ? 'eager' : null"
                  [attr.fetchpriority]="i === 0 ? 'high' : null"
                  alt=""
                />
              }
            }
          </div>
        }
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
      @if (cantidad() > 1) {
        <button type="button" class="flecha anterior" (click)="ir(actual() - 1)">
          <span class="solo-lectores">Foto anterior</span>
        </button>
        <button type="button" class="flecha siguiente" (click)="ir(actual() + 1)">
          <span class="solo-lectores">Foto siguiente</span>
        </button>
        <div class="controles">
          @for (foto of bloque().fotos; track foto; let i = $index) {
            <button
              type="button"
              class="punto"
              [class.actual]="i === actual()"
              [attr.aria-current]="i === actual() ? 'true' : null"
              (click)="ir(i)"
            >
              <span class="solo-lectores">Foto {{ i + 1 }} de {{ cantidad() }}</span>
            </button>
          }
          @if (automatico()) {
            <button
              type="button"
              class="pausa"
              [attr.aria-pressed]="pausaManual()"
              (click)="pausaManual.set(!pausaManual())"
            >
              <span aria-hidden="true">{{ pausaManual() ? '▶' : '❚❚' }}</span>
              <span class="solo-lectores">{{
                pausaManual() ? 'Reanudar las fotos' : 'Pausar las fotos'
              }}</span>
            </button>
          }
        </div>
      }
    </section>
  `,
  styles: `
    .portada {
      position: relative;
      min-height: 62vh;
      display: grid;
      align-items: end;
      overflow: hidden;
      color: #fff;
      background: var(--color-principal);
    }
    .sin-fotos {
      min-height: 40vh;
      color: var(--texto-sobre-principal);
    }
    .fundido,
    .tira {
      position: absolute;
      inset: 0;
    }
    .fundido img {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      object-fit: cover;
      opacity: 0;
      transition: opacity 1.2s ease;
    }
    .fundido img.activa {
      opacity: 1;
      /* Zoom muy lento mientras la foto está a la vista ("efecto Ken Burns"). Se apaga con "reducir movimiento". */
      animation: acercar calc(var(--duracion, 6000ms) + 1200ms) ease-out forwards;
    }
    @keyframes acercar {
      from {
        transform: scale(1);
      }
      to {
        transform: scale(1.06);
      }
    }
    .tira {
      display: flex;
      overflow-x: auto;
      scroll-snap-type: x mandatory;
      scrollbar-width: none;
    }
    .tira::-webkit-scrollbar {
      display: none;
    }
    .tira img {
      flex: 0 0 100%;
      width: 100%;
      height: 100%;
      object-fit: cover;
      scroll-snap-align: start;
    }
    .texto {
      position: relative;
      padding: 2.5rem clamp(1.25rem, 5vw, 3rem) 3.25rem;
      background: linear-gradient(transparent, rgba(0, 0, 0, 0.72));
      pointer-events: none;
    }
    .texto a {
      pointer-events: auto;
    }
    h1 {
      margin: 0 0 0.5rem;
      max-width: 22ch;
      font-size: clamp(2.2rem, 6vw, 4rem);
      text-transform: uppercase;
    }
    p {
      margin: 0 0 1.25rem;
      max-width: 50ch;
      font-size: 1.15rem;
    }
    .controles {
      position: absolute;
      right: clamp(1rem, 4vw, 2.5rem);
      bottom: 1rem;
      display: flex;
      align-items: center;
      gap: 0.4rem;
    }
    .controles button {
      min-height: 0;
      padding: 0;
      box-shadow: none;
    }
    .punto {
      width: 0.6rem;
      height: 0.6rem;
      border-radius: 999px;
      background: rgba(255, 255, 255, 0.5);
      transition:
        width 0.3s ease,
        background 0.3s ease;
    }
    .punto.actual {
      width: 1.6rem;
      background: var(--color-principal);
    }
    .pausa {
      width: 2rem;
      height: 2rem;
      margin-left: 0.4rem;
      border-radius: 50%;
      background: rgba(0, 0, 0, 0.45);
      color: #fff;
      font-size: 0.7rem;
    }
    .flecha {
      position: absolute;
      top: 45%;
      width: 2.75rem;
      height: 2.75rem;
      padding: 0;
      border-radius: 50%;
      background: rgba(0, 0, 0, 0.35);
      opacity: 0;
      transition: opacity 0.2s ease;
    }
    .flecha::before {
      content: '';
      position: absolute;
      inset: 0;
      margin: auto;
      width: 0.65rem;
      height: 0.65rem;
      border-left: 2px solid #fff;
      border-bottom: 2px solid #fff;
    }
    .anterior {
      left: 1rem;
    }
    .anterior::before {
      transform: translateX(2px) rotate(45deg);
    }
    .siguiente {
      right: 1rem;
    }
    .siguiente::before {
      transform: translateX(-2px) rotate(-135deg);
    }
    /* Las flechas aparecen en la compu al pasar el mouse; en el celular se desliza con el dedo. */
    @media (hover: hover) {
      .portada:hover .flecha,
      .flecha:focus-visible {
        opacity: 1;
      }
    }
  `,
})
export class BloquePortada {
  readonly bloque = input.required<Portada>();
  /** A dónde lleva el botón: al formulario de inscripción (ADR-0010). La portada mínima lo cambia por /ingresar. */
  readonly enlaceBoton = input('/inscripcion');
  protected readonly url = (id: string) => urlFoto(id, '1600');
  protected readonly srcset = srcsetFoto;

  private readonly documento = inject(DOCUMENT);
  private readonly tira = viewChild<ElementRef<HTMLElement>>('tira');

  protected readonly actual = signal(0);
  protected readonly pausaManual = signal(false);
  protected readonly enfocado = signal(false);
  private readonly mouseEncima = signal(false);
  private readonly pestanaVisible = signal(true);
  /** false en el servidor y hasta el primer dibujo en el navegador: ahí no hay temporizadores ni fotos extra. */
  private readonly enNavegador = signal(false);
  private readonly reducirMovimiento = signal(false);
  /** Hasta qué foto se llegó: se baja la que sigue, no todas de entrada. */
  private readonly alcance = signal(0);
  private temporizador: ReturnType<typeof setTimeout> | null = null;
  private toqueX: number | null = null;

  protected readonly cantidad = computed(() => this.bloque().fotos.length);
  protected readonly efecto = computed(() => this.bloque().efecto ?? 'FUNDIDO');
  protected readonly automatico = computed(
    () => (this.bloque().movimiento ?? 'AUTOMATICO') === 'AUTOMATICO',
  );
  protected readonly duracion = computed(
    () => DURACION_MS[this.bloque().velocidad ?? 'NORMAL'] ?? 6000,
  );
  /** ¿Avanza sola ahora? Todas las condiciones juntas, en un solo lugar. */
  readonly avanzando = computed(
    () =>
      this.enNavegador() &&
      this.automatico() &&
      this.cantidad() > 1 &&
      !this.pausaManual() &&
      !this.mouseEncima() &&
      !this.enfocado() &&
      this.pestanaVisible() &&
      !this.reducirMovimiento(),
  );

  constructor() {
    const destruir = inject(DestroyRef);
    afterNextRender(() => {
      const ventana = this.documento.defaultView;
      this.reducirMovimiento.set(
        ventana?.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false,
      );
      const alCambiarPestana = () => this.pestanaVisible.set(!this.documento.hidden);
      this.documento.addEventListener('visibilitychange', alCambiarPestana);
      destruir.onDestroy(() =>
        this.documento.removeEventListener('visibilitychange', alCambiarPestana),
      );
      this.enNavegador.set(true);
    });
    // Un solo temporizador, reprogramado cada vez que cambia la foto o algo que lo pausa.
    effect(() => {
      const avanza = this.avanzando();
      this.actual();
      untracked(() => {
        this.cancelar();
        if (avanza) {
          this.temporizador = setTimeout(() => this.ir(this.actual() + 1), this.duracion());
        }
      });
    });
    destruir.onDestroy(() => this.cancelar());
  }

  /** Muestra la foto i (da la vuelta en los dos sentidos). */
  ir(i: number): void {
    const n = this.cantidad();
    if (n === 0) return;
    const destino = ((i % n) + n) % n;
    this.actual.set(destino);
    this.alcance.update((a) => Math.max(a, destino));
    const tira = this.tira()?.nativeElement;
    if (tira) {
      tira.scrollTo?.({ left: destino * tira.clientWidth, behavior: 'smooth' });
    }
  }

  protected debeCargar(i: number): boolean {
    return this.enNavegador() && i <= this.alcance() + 1;
  }

  protected conMouse(evento: PointerEvent, encima: boolean): void {
    if (evento.pointerType === 'mouse') {
      this.mouseEncima.set(encima);
    }
  }

  /** En "deslizar", si la persona movió la tira con el dedo, los puntitos la siguen. */
  protected alDeslizar(): void {
    const tira = this.tira()?.nativeElement;
    if (tira && tira.clientWidth > 0) {
      const i = Math.round(tira.scrollLeft / tira.clientWidth);
      if (i !== this.actual()) {
        this.actual.set(i);
        this.alcance.update((a) => Math.max(a, i));
      }
    }
  }

  /** En "fundido", deslizar con el dedo también cambia de foto. */
  protected empezarToque(evento: TouchEvent): void {
    this.toqueX = evento.touches[0]?.clientX ?? null;
  }

  protected terminarToque(evento: TouchEvent): void {
    const fin = evento.changedTouches[0]?.clientX;
    if (this.toqueX !== null && fin !== undefined && Math.abs(fin - this.toqueX) > 40) {
      this.ir(this.actual() + (fin < this.toqueX ? 1 : -1));
    }
    this.toqueX = null;
  }

  private cancelar(): void {
    if (this.temporizador) {
      clearTimeout(this.temporizador);
      this.temporizador = null;
    }
  }
}
