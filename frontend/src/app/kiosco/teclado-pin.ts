import { Component, OnInit, computed, input, output, signal } from '@angular/core';

/**
 * Teclado numérico grande para la tablet (ADR-0016): primero el DNI (si hace falta) y después el PIN de 6 dígitos,
 * que se ve como puntitos. Con el sexto dígito se envía solo. No usa el teclado del sistema: en una tablet de pared
 * es más cómodo y no autocompleta ni guarda nada.
 */
@Component({
  selector: 'app-teclado-pin',
  styles: `
    .panel {
      background: #fff;
      color: #111827;
      border-radius: 16px;
      padding: 1.5rem;
      max-width: 22rem;
      margin: 0 auto;
      text-align: center;
    }
    .visor {
      font-size: 2rem;
      letter-spacing: 0.4rem;
      min-height: 3rem;
      margin: 0.5rem 0 1rem;
    }
    .teclas {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 0.6rem;
    }
    .teclas button {
      font-size: 1.6rem;
      padding: 0.9rem 0;
    }
    .error {
      color: #b42318;
      min-height: 1.5rem;
    }
  `,
  template: `
    <div class="panel" role="dialog" [attr.aria-label]="titulo()">
      <h2>{{ titulo() }}</h2>
      <p class="secundario">{{ paso() === 'dni' ? 'Escribí tu DNI' : 'Escribí tu PIN' }}</p>
      <div class="visor" aria-live="polite">
        {{ paso() === 'dni' ? dni() || '—' : puntos() }}
      </div>
      <p class="error" role="alert">{{ error() }}</p>
      <div class="teclas">
        @for (n of numeros; track n) {
          <button type="button" class="secundaria" [disabled]="ocupado()" (click)="tocar(n)">
            {{ n }}
          </button>
        }
        <button type="button" class="secundaria" (click)="borrar()" aria-label="Borrar">⌫</button>
        <button type="button" class="secundaria" [disabled]="ocupado()" (click)="tocar('0')">
          0
        </button>
        @if (paso() === 'dni') {
          <button type="button" [disabled]="dni().length < 6" (click)="paso.set('pin')">
            Seguir
          </button>
        } @else {
          <span></span>
        }
      </div>
      <p><button type="button" class="secundaria" (click)="cancelar.emit()">Cancelar</button></p>
    </div>
  `,
})
export class TecladoPin implements OnInit {
  readonly titulo = input.required<string>();
  /** Si hay que pedir el DNI antes del PIN (no se tocó una tarjeta del tablero). */
  readonly pideDni = input(true);
  readonly error = input('');
  readonly ocupado = input(false);
  readonly listo = output<{ dni: string; pin: string }>();
  readonly cancelar = output<void>();

  protected readonly numeros = ['1', '2', '3', '4', '5', '6', '7', '8', '9'];
  protected readonly paso = signal<'dni' | 'pin'>('dni');
  protected readonly dni = signal('');
  private readonly pin = signal('');
  protected readonly puntos = computed(
    () => '●'.repeat(this.pin().length) + '○'.repeat(6 - this.pin().length),
  );

  ngOnInit(): void {
    if (!this.pideDni()) this.paso.set('pin');
  }

  /** Para reintentar después de un PIN incorrecto. */
  limpiarPin(): void {
    this.pin.set('');
  }

  protected tocar(digito: string): void {
    if (this.paso() === 'dni') {
      if (this.dni().length < 12) this.dni.update((d) => d + digito);
      return;
    }
    if (this.pin().length >= 6) return;
    this.pin.update((p) => p + digito);
    if (this.pin().length === 6) this.listo.emit({ dni: this.dni(), pin: this.pin() });
  }

  protected borrar(): void {
    if (this.paso() === 'dni') this.dni.update((d) => d.slice(0, -1));
    else if (this.pin().length === 0 && this.pideDni()) this.paso.set('dni');
    else this.pin.update((p) => p.slice(0, -1));
  }
}
