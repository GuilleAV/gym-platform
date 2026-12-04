import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { textoDeEspera } from './texto-de-espera';
import { SesionService } from './sesion.service';

/**
 * Ingreso con correo y contraseña (ADR-0008): la pantalla principal, igual para todos.
 *
 * Los atributos `autocomplete` ("username" y "current-password") son los que le dicen al navegador que
 * este formulario es de ingreso: así Chrome, Edge o el celular ofrecen guardar la contraseña y la
 * completan solos la próxima vez. Ese es el "recordarme": lo resuelve el navegador, no el sistema.
 */
@Component({
  selector: 'app-paso-clave',
  imports: [ReactiveFormsModule],
  template: `
    <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="ingresar()">
      <h2>Ingresar</h2>
      <label>
        Correo
        <input
          type="email"
          name="email"
          formControlName="email"
          autocomplete="username"
          inputmode="email"
        />
      </label>
      <label>
        Contraseña
        <input
          [type]="verClave() ? 'text' : 'password'"
          name="password"
          formControlName="clave"
          autocomplete="current-password"
        />
      </label>
      <button type="button" class="secundaria" (click)="verClave.set(!verClave())">
        {{ verClave() ? 'Ocultar contraseña' : 'Mostrar contraseña' }}
      </button>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
      <button type="submit" [disabled]="formulario.invalid || enviando()">Ingresar</button>
      <button
        type="button"
        class="secundaria"
        (click)="olvide.emit(formulario.controls.email.value)"
      >
        Olvidé mi contraseña
      </button>
    </form>
  `,
})
export class PasoClave implements OnInit {
  private readonly sesion = inject(SesionService);

  readonly emailInicial = input('');
  /** Quiere recuperar la contraseña: se pasa el correo que ya escribió, para no tipearlo dos veces. */
  readonly olvide = output<string>();

  /** Mostrar lo que se escribe: menos errores al tipear en el celular. */
  protected readonly verClave = signal(false);
  protected readonly error = signal('');
  protected readonly enviando = signal(false);
  protected readonly formulario = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    clave: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  ngOnInit(): void {
    this.formulario.controls.email.setValue(this.emailInicial());
  }

  protected async ingresar(): Promise<void> {
    if (this.formulario.invalid || this.enviando()) {
      return;
    }
    this.enviando.set(true);
    this.error.set('');
    const { email, clave } = this.formulario.getRawValue();
    try {
      const resultado = await this.sesion.ingresar(email.trim(), clave);
      switch (resultado.tipo) {
        case 'ok':
          this.formulario.reset(); // el servicio ya cargó al usuario: la pantalla principal lo muestra
          break;
        case 'invalido':
          this.error.set('Correo o contraseña incorrectos');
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
}
