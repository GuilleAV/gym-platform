import { Component, DestroyRef, OnInit, inject, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { textoDeEspera } from './texto-de-espera';
import { LARGO_MINIMO_CLAVE, SesionService } from './sesion.service';

/** Mismo tiempo mínimo entre envíos que el backend (gym.seguridad.codigo-correo.espera-entre-envios). */
export const ESPERA_REENVIO_SEGUNDOS = 60;

/**
 * "Olvidé mi contraseña", paso 2: el código que llegó por correo y la contraseña nueva (ADR-0008 §3).
 * Si sale bien, queda adentro. `autocomplete="new-password"` hace que el navegador ofrezca guardarla.
 */
@Component({
  selector: 'app-paso-restablecer',
  imports: [ReactiveFormsModule],
  template: `
    <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="restablecer()">
      <h2>Elegí una contraseña nueva</h2>
      <p class="secundario">
        Si <strong>{{ email() }}</strong> está registrado, te llegó un código de 6 dígitos. Vale por
        10 minutos.
      </p>
      <!-- El correo, oculto: le dice al navegador para qué cuenta es la contraseña que va a guardar. -->
      <input type="email" name="email" autocomplete="username" [value]="email()" hidden readonly />
      <label>
        Código del correo
        <input
          class="monoespaciado"
          formControlName="codigo"
          inputmode="numeric"
          autocomplete="one-time-code"
          maxlength="6"
          placeholder="123456"
        />
      </label>
      <label>
        Contraseña nueva (mínimo {{ largoMinimo }} caracteres)
        <input
          [type]="verClave() ? 'text' : 'password'"
          name="new-password"
          formControlName="clave"
          autocomplete="new-password"
        />
      </label>
      <button type="button" class="secundaria" (click)="verClave.set(!verClave())">
        {{ verClave() ? 'Ocultar contraseña' : 'Mostrar contraseña' }}
      </button>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
      @if (aviso()) {
        <p class="secundario" role="status">{{ aviso() }}</p>
      }
      <button type="submit" [disabled]="formulario.invalid || enviando()">
        Cambiar contraseña
      </button>
      <button
        type="button"
        class="secundaria"
        [disabled]="esperaReenvio() > 0"
        (click)="reenviar()"
      >
        @if (esperaReenvio() > 0) {
          Reenviar código en {{ esperaReenvio() }} s
        } @else {
          Reenviar código
        }
      </button>
      <button type="button" class="secundaria" (click)="volver.emit()">Volver a ingresar</button>
    </form>
  `,
})
export class PasoRestablecer implements OnInit {
  private readonly sesion = inject(SesionService);
  private readonly destruccion = inject(DestroyRef);

  readonly email = input.required<string>();
  readonly volver = output<void>();

  protected readonly largoMinimo = LARGO_MINIMO_CLAVE;
  protected readonly verClave = signal(false);
  protected readonly error = signal('');
  protected readonly aviso = signal('');
  protected readonly enviando = signal(false);
  protected readonly esperaReenvio = signal(ESPERA_REENVIO_SEGUNDOS);
  protected readonly formulario = new FormGroup({
    codigo: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^\d{6}$/)],
    }),
    clave: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.minLength(LARGO_MINIMO_CLAVE)],
    }),
  });

  ngOnInit(): void {
    this.iniciarCuentaRegresiva();
  }

  protected async restablecer(): Promise<void> {
    if (this.formulario.invalid || this.enviando()) {
      return;
    }
    this.enviando.set(true);
    this.error.set('');
    this.aviso.set('');
    const { codigo, clave } = this.formulario.getRawValue();
    try {
      const resultado = await this.sesion.restablecerClave(this.email(), codigo, clave);
      switch (resultado.tipo) {
        case 'ok':
          break; // el servicio ya cargó al usuario: la pantalla principal lo muestra
        case 'invalido':
          this.error.set('El código no es correcto o ya venció. Revisalo o pedí uno nuevo.');
          this.formulario.controls.codigo.reset();
          break;
        case 'clave-invalida':
          this.error.set(resultado.mensaje);
          break;
        case 'bloqueado':
          this.error.set(
            `Demasiados intentos fallidos. Probá de nuevo en ${textoDeEspera(resultado.segundos)}.`,
          );
          break;
      }
    } catch {
      this.error.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected async reenviar(): Promise<void> {
    this.error.set('');
    try {
      await this.sesion.solicitarRecuperacion(this.email());
      this.aviso.set('Te mandamos un código nuevo. El anterior ya no sirve.');
      this.esperaReenvio.set(ESPERA_REENVIO_SEGUNDOS);
      this.iniciarCuentaRegresiva();
    } catch {
      this.error.set('No se pudo conectar con el servidor. Probá de nuevo.');
    }
  }

  /** Cuenta de a un segundo hasta 0. Se limpia sola si el componente se destruye (DestroyRef). */
  private iniciarCuentaRegresiva(): void {
    const intervalo = setInterval(() => {
      this.esperaReenvio.update((s) => Math.max(0, s - 1));
      if (this.esperaReenvio() === 0) {
        clearInterval(intervalo);
      }
    }, 1000);
    this.destruccion.onDestroy(() => clearInterval(intervalo));
  }
}
