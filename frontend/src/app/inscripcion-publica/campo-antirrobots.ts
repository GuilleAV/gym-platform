import {
  CUSTOM_ELEMENTS_SCHEMA,
  Component,
  ElementRef,
  InjectionToken,
  afterNextRender,
  inject,
  output,
  signal,
  viewChild,
} from '@angular/core';

/**
 * Carga el widget de ALTCHA (y sus textos en español). Es un token para que los tests lo reemplacen: el navegador
 * simulado de los tests no corre Web Workers.
 */
export const CARGAR_ALTCHA = new InjectionToken<() => Promise<unknown>>('CARGAR_ALTCHA', {
  providedIn: 'root',
  factory: () => () => Promise.all([import('altcha'), import('altcha/i18n/es-419')]),
});

/** Lo que manda el widget en su evento "statechange". */
interface CambioDeEstado {
  state: string;
  payload?: string;
}

/**
 * El desafío antirrobots del formulario (ADR-0010). Usa el widget oficial de ALTCHA, que es un "web component"
 * (un elemento HTML propio, <altcha-widget>): por eso el CUSTOM_ELEMENTS_SCHEMA, que le dice a Angular que no se
 * queje de una etiqueta que no es un componente suyo.
 *
 * El widget pide un desafío al backend, lo resuelve en segundo plano (Web Workers, sin trabar la pantalla) y avisa
 * con la solución. Este componente solo la reenvía: {@link solucion} emite el texto, o null si se perdió (venció o
 * hubo un error).
 */
@Component({
  selector: 'app-campo-antirrobots',
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  template: `
    @if (cargado()) {
      <altcha-widget
        #widget
        challenge="/api/inscripcion/desafio"
        language="es-419"
        auto="onfocus"
        (statechange)="alCambiar($event)"
      ></altcha-widget>
    } @else {
      <p class="secundario">Preparando la verificación…</p>
    }
  `,
})
export class CampoAntirrobots {
  readonly solucion = output<string | null>();
  protected readonly cargado = signal(false);
  private readonly widget = viewChild<ElementRef<HTMLElement & { reset?: () => void }>>('widget');
  private readonly cargar = inject(CARGAR_ALTCHA);

  constructor() {
    // afterNextRender: solo en el navegador (nunca en el servidor) y recién cuando la pantalla ya se dibujó. El
    // código del widget se descarga en ese momento: quien no abre el formulario nunca lo baja.
    afterNextRender(async () => {
      await this.cargar();
      this.cargado.set(true);
    });
  }

  protected alCambiar(evento: Event): void {
    const detalle = (evento as CustomEvent<CambioDeEstado>).detail;
    if (detalle?.state === 'verified' && detalle.payload) {
      this.solucion.emit(detalle.payload);
    } else if (detalle?.state === 'expired' || detalle?.state === 'error') {
      this.solucion.emit(null);
    }
  }

  /** Para otro intento: el desafío anterior ya se usó (o venció). */
  reiniciar(): void {
    this.widget()?.nativeElement.reset?.();
    this.solucion.emit(null);
  }
}
