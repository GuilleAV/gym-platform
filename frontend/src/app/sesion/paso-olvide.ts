import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { SesionService } from './sesion.service';

/** "Olvidé mi contraseña", paso 1: el correo al que se manda el código (ADR-0008 §3). */
@Component({
  selector: 'app-paso-olvide',
  imports: [ReactiveFormsModule],
  template: `
    <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="continuar()">
      <h2>¿Olvidaste tu contraseña?</h2>
      <p class="secundario">Te mandamos un código a tu correo para que elijas una nueva.</p>
      <label>
        Correo
        <input type="email" formControlName="email" autocomplete="username" inputmode="email" />
      </label>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
      <button type="submit" [disabled]="formulario.invalid || enviando()">Enviar código</button>
      <button
        type="button"
        class="secundaria"
        (click)="volver.emit(formulario.controls.email.value)"
      >
        Volver a ingresar
      </button>
    </form>
  `,
})
export class PasoOlvide implements OnInit {
  private readonly sesion = inject(SesionService);

  readonly emailInicial = input('');
  /** Se pidió el código: pasar a la pantalla para escribirlo junto con la contraseña nueva. */
  readonly codigoEnviado = output<string>();
  readonly volver = output<string>();

  protected readonly error = signal('');
  protected readonly enviando = signal(false);
  protected readonly formulario = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
  });

  ngOnInit(): void {
    this.formulario.controls.email.setValue(this.emailInicial());
  }

  protected async continuar(): Promise<void> {
    if (this.formulario.invalid || this.enviando()) {
      return;
    }
    this.enviando.set(true);
    this.error.set('');
    const email = this.formulario.controls.email.value.trim();
    try {
      if (await this.sesion.solicitarRecuperacion(email)) {
        this.codigoEnviado.emit(email);
      } else {
        this.error.set('Revisá el correo: no parece válido.');
      }
    } catch {
      this.error.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }
}
