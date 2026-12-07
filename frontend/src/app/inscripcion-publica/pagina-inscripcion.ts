import { Component, inject, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { traducirError } from '../ficha/ficha.modelos';
import { CampoAntirrobots } from './campo-antirrobots';
import { InscripcionPublicaService } from './inscripcion-publica.service';

/**
 * /inscripcion: el formulario de la página pública (ADR-0010). Al enviarlo, el interesado recibe un correo para
 * confirmar; después lo revisa la recepción. La pantalla dice siempre lo mismo, exista o no el correo.
 */
@Component({
  selector: 'app-pagina-inscripcion',
  imports: [ReactiveFormsModule, RouterLink, CampoAntirrobots],
  styles: `
    /* El campo trampa: fuera de la pantalla para las personas (y para los lectores de pantalla), pero un robot que
       completa todos los campos del HTML lo llena. No se usa display:none porque algunos robots lo saltean. */
    .trampa {
      position: absolute;
      left: -10000px;
      width: 1px;
      height: 1px;
      overflow: hidden;
    }
  `,
  template: `
    <p><a routerLink="/" class="volver">Volver</a></p>

    @if (enviado()) {
      <section class="tarjeta" role="status">
        <h2>Revisá tu correo</h2>
        <p>
          Te mandamos un enlace a <strong>{{ enviado() }}</strong> para confirmar que es tuyo.
          Después, el gimnasio revisa tu pedido y te escribe para que completes tu ficha.
        </p>
        <p class="secundario">
          Si no te llega en unos minutos, revisá el correo no deseado. El enlace vence en 24 horas.
        </p>
      </section>
    } @else {
      <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="enviar()">
        <h2>Inscribite</h2>
        <p class="secundario">Completá tus datos y te escribimos para seguir.</p>
        <label>Nombre <input formControlName="nombre" autocomplete="given-name" /></label>
        <label>Apellido <input formControlName="apellido" autocomplete="family-name" /></label>
        <label>Correo <input type="email" formControlName="email" autocomplete="email" /></label>
        <label
          >Celular <input formControlName="celular" inputmode="tel" autocomplete="tel"
        /></label>
        <label
          >Fecha de nacimiento
          <input type="date" formControlName="fechaNacimiento" autocomplete="bday"
        /></label>
        <div class="trampa" aria-hidden="true">
          <label
            >Tu sitio web
            <input formControlName="sitioWeb" tabindex="-1" autocomplete="off" name="sitioWeb"
          /></label>
        </div>

        <app-campo-antirrobots (solucion)="solucion.set($event)" />

        @if (errores().length > 0) {
          <ul class="error" role="alert">
            @for (e of errores(); track e) {
              <li>{{ traducir(e) }}</li>
            }
          </ul>
        }
        <button type="submit" [disabled]="formulario.invalid || !solucion() || ocupado()">
          {{ ocupado() ? 'Enviando…' : 'Enviar' }}
        </button>
        @if (!solucion()) {
          <p class="secundario">Para enviar, marcá la verificación de arriba.</p>
        }
      </form>
    }
  `,
})
export class PaginaInscripcion {
  private readonly servicio = inject(InscripcionPublicaService);
  private readonly antirrobots = viewChild(CampoAntirrobots);

  protected readonly traducir = traducirError;
  protected readonly solucion = signal<string | null>(null);
  protected readonly ocupado = signal(false);
  protected readonly errores = signal<string[]>([]);
  /** El correo al que se mandó la confirmación (o vacío si todavía no se envió). */
  protected readonly enviado = signal('');

  protected readonly formulario = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    apellido: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    celular: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    fechaNacimiento: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    sitioWeb: new FormControl('', { nonNullable: true }),
  });

  protected async enviar(): Promise<void> {
    const solucion = this.solucion();
    if (this.formulario.invalid || !solucion || this.ocupado()) {
      return;
    }
    this.ocupado.set(true);
    this.errores.set([]);
    const datos = this.formulario.getRawValue();
    try {
      const r = await this.servicio.enviar({
        ...datos,
        email: datos.email.trim(),
        altcha: solucion,
      });
      if (r.tipo === 'ok') {
        this.enviado.set(datos.email.trim());
      } else if (r.tipo === 'errores') {
        this.errores.set(r.errores);
        // Si el problema fue la verificación (venció o ya se usó), hace falta una nueva. Si fue un dato, no: el
        // backend no gasta el desafío cuando los datos están mal.
        if (r.errores.some((e) => e.startsWith('altcha'))) {
          this.antirrobots()?.reiniciar();
        }
      } else {
        this.errores.set([r.mensaje]);
      }
    } catch {
      this.errores.set(['No se pudo conectar con el servidor. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }
}
