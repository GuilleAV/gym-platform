import { Component, inject, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { traducirError } from '../ficha/ficha.modelos';
import { CampoAntirrobots } from './campo-antirrobots';
import { InscripcionPublicaService } from './inscripcion-publica.service';

/**
 * /postulacion: "Trabajá con nosotros" (UC-03, ADR-0013). Mismo recorrido que la inscripción: correo para
 * confirmar, después lo revisa el administrador. La pantalla dice siempre lo mismo, exista o no el correo.
 */
@Component({
  selector: 'app-pagina-postulacion',
  imports: [ReactiveFormsModule, RouterLink, CampoAntirrobots],
  styles: `
    .trampa {
      position: absolute;
      left: -10000px;
      width: 1px;
      height: 1px;
      overflow: hidden;
    }
    textarea {
      width: 100%;
      min-height: 5rem;
    }
  `,
  template: `
    <p><a routerLink="/" class="volver">Volver</a></p>

    @if (enviado()) {
      <section class="tarjeta" role="status">
        <h2>Revisá tu correo</h2>
        <p>
          Te mandamos un enlace a <strong>{{ enviado() }}</strong> para confirmar que es tuyo.
          Después, el gimnasio revisa tu postulación y te escribe.
        </p>
        <p class="secundario">Si no te llega en unos minutos, revisá el correo no deseado.</p>
      </section>
    } @else {
      <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="enviar()">
        <h2>Trabajá con nosotros</h2>
        <p class="secundario">¿Sos profe? Contanos sobre vos y te escribimos.</p>
        <label>Nombre <input formControlName="nombre" autocomplete="given-name" /></label>
        <label>Apellido <input formControlName="apellido" autocomplete="family-name" /></label>
        <label>Correo <input type="email" formControlName="email" autocomplete="email" /></label>
        <label
          >Celular <input formControlName="celular" inputmode="tel" autocomplete="tel"
        /></label>
        <label
          >Formación
          <textarea
            formControlName="formacion"
            maxlength="1000"
            placeholder="Títulos, cursos, certificaciones"
          ></textarea>
        </label>
        <label
          >Especialidades
          <input
            formControlName="especialidades"
            maxlength="300"
            placeholder="Musculación, funcional, pilates…"
        /></label>
        <label
          >Presentación (opcional)
          <textarea
            formControlName="presentacion"
            maxlength="1000"
            placeholder="Tu experiencia, en pocas líneas"
          ></textarea>
        </label>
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
          {{ ocupado() ? 'Enviando…' : 'Enviar postulación' }}
        </button>
      </form>
    }
  `,
})
export class PaginaPostulacion {
  private readonly servicio = inject(InscripcionPublicaService);
  private readonly antirrobots = viewChild(CampoAntirrobots);

  protected readonly traducir = traducirError;
  protected readonly solucion = signal<string | null>(null);
  protected readonly ocupado = signal(false);
  protected readonly errores = signal<string[]>([]);
  protected readonly enviado = signal('');

  private readonly requerido = (largo: number) =>
    new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(largo)],
    });

  protected readonly formulario = new FormGroup({
    nombre: this.requerido(80),
    apellido: this.requerido(80),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    celular: this.requerido(20),
    formacion: this.requerido(1000),
    especialidades: this.requerido(300),
    presentacion: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(1000)],
    }),
    sitioWeb: new FormControl('', { nonNullable: true }),
  });

  protected async enviar(): Promise<void> {
    const solucion = this.solucion();
    if (this.formulario.invalid || !solucion || this.ocupado()) return;
    this.ocupado.set(true);
    this.errores.set([]);
    const datos = this.formulario.getRawValue();
    try {
      const r = await this.servicio.postular({
        ...datos,
        email: datos.email.trim(),
        altcha: solucion,
      });
      if (r.tipo === 'ok') {
        this.enviado.set(datos.email.trim());
      } else if (r.tipo === 'errores') {
        this.errores.set(r.errores);
        if (r.errores.some((e) => e.startsWith('altcha'))) this.antirrobots()?.reiniciar();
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
