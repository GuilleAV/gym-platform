import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DatosFicha, OBJETIVOS, traducirError } from '../ficha/ficha.modelos';
import { PlanDelAlumno } from '../planes/plan-del-alumno';
import { CuentaDelAlumno } from '../cobros/cuenta-del-alumno';
import { KioscoService } from '../kiosco/kiosco.service';
import { AlumnosService, DetalleAlumno, Resultado } from './alumnos.service';

const texto = (requerido = false) =>
  new FormControl('', { nonNullable: true, validators: requerido ? [Validators.required] : [] });

/**
 * /alumnos/:id: ver y editar la ficha de un alumno, darlo de baja o reactivarlo (ALU-01, ADR-0014).
 * El correo no se edita acá: está atado a su cuenta.
 */
@Component({
  selector: 'app-pagina-alumno',
  imports: [ReactiveFormsModule, RouterLink, PlanDelAlumno, CuentaDelAlumno],
  styles: `
    fieldset {
      border: 1px solid var(--borde);
      border-radius: 8px;
      margin: 0.75rem 0;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      align-items: end;
    }
  `,
  template: `
    <p><a routerLink="/alumnos" class="volver">Alumnos</a></p>

    @if (alumno(); as a) {
      <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="guardar(a)">
        <h2>{{ a.apellido }}, {{ a.nombre }}</h2>
        <p class="secundario">
          {{ textoEstado(a.estado) }}
          · {{ a.email ?? 'sin correo' }} ·
          {{ a.tieneCuenta ? 'usa la app' : 'sin cuenta en la app' }}
          @if (a.esMenor) {
            · <strong>menor de edad</strong>
          }
        </p>

        <fieldset>
          <legend>Datos personales</legend>
          <label>Nombre <input formControlName="nombre" /></label>
          <label>Apellido <input formControlName="apellido" /></label>
          <label>Celular <input formControlName="celular" inputmode="tel" /></label>
          <label>Fecha de nacimiento <input type="date" formControlName="fechaNacimiento" /></label>
          <label>DNI <input formControlName="dni" /></label>
          <label>Dirección <input formControlName="direccion" /></label>
          <label
            >Objetivo
            <select formControlName="objetivo">
              <option value="">—</option>
              @for (o of objetivos; track o.valor) {
                <option [value]="o.valor">{{ o.texto }}</option>
              }
            </select>
          </label>
        </fieldset>
        <fieldset>
          <legend>Contacto de emergencia</legend>
          <label>Nombre <input formControlName="emergenciaNombre" /></label>
          <label>Teléfono <input formControlName="emergenciaTelefono" inputmode="tel" /></label>
        </fieldset>
        @if (a.esMenor) {
          <fieldset>
            <legend>Responsable</legend>
            <label>Nombre <input formControlName="responsableNombre" /></label>
            <label>DNI <input formControlName="responsableDni" /></label>
            <label>Teléfono <input formControlName="responsableTelefono" inputmode="tel" /></label>
            <label>Correo <input type="email" formControlName="responsableEmail" /></label>
            <label
              >Vínculo
              <select formControlName="responsableVinculo">
                <option value="">—</option>
                <option value="MADRE">Madre</option>
                <option value="PADRE">Padre</option>
                <option value="TUTOR">Tutor/a</option>
              </select>
            </label>
          </fieldset>
        }

        @if (errores().length) {
          <ul class="error" role="alert">
            @for (e of errores(); track e) {
              <li>{{ traducir(e) }}</li>
            }
          </ul>
        }
        <button type="submit" [disabled]="formulario.invalid || ocupado()">Guardar cambios</button>
      </form>

      <app-plan-del-alumno
        [alumnoId]="a.id"
        [activo]="a.estado !== 'INACTIVO'"
        (cambio)="versionCuenta.update((v) => v + 1)"
      />
      <app-cuenta-del-alumno [alumnoId]="a.id" [version]="versionCuenta()" />

      <section class="tarjeta">
        <h3>PIN del kiosco</h3>
        <p class="secundario">
          Para quien no usa la app: que elija 6 números y los escriba acá. Con su DNI y ese PIN usa
          la tablet.
        </p>
        <div class="acciones">
          <label
            >PIN nuevo
            <input
              name="pinKiosco"
              type="password"
              inputmode="numeric"
              maxlength="6"
              autocomplete="off"
              [value]="pin()"
              (input)="pin.set(valor($event))"
          /></label>
          <button
            type="button"
            class="secundaria"
            [disabled]="pin().length !== 6 || ocupado()"
            (click)="guardarPin(a)"
          >
            Guardar PIN
          </button>
        </div>
      </section>

      <section class="tarjeta">
        @if (a.estado === 'ACTIVO') {
          <h3>Dar de baja</h3>
          <p class="secundario">
            Deja de poder entrar a la app. No se borra nada: su historial queda y se puede
            reactivar.
          </p>
          <div class="acciones">
            <label
              >Motivo (interno, opcional)
              <input name="motivoBaja" maxlength="200" (input)="motivo.set(valor($event))"
            /></label>
            <button type="button" class="secundaria" [disabled]="ocupado()" (click)="baja(a)">
              Dar de baja
            </button>
          </div>
        } @else if (a.estado === 'INACTIVO') {
          <h3>Dado de baja</h3>
          <button type="button" [disabled]="ocupado()" (click)="reactivar(a)">Reactivar</button>
        } @else {
          <p class="secundario">
            La inscripción todavía no terminó. Seguila desde
            <a routerLink="/recepcion">Recepción</a>.
          </p>
        }
      </section>
    }
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
  `,
})
export class PaginaAlumno implements OnInit {
  private readonly servicio = inject(AlumnosService);
  private readonly kiosco = inject(KioscoService);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  protected readonly traducir = traducirError;
  protected readonly objetivos = OBJETIVOS;
  protected readonly alumno = signal<DetalleAlumno | null>(null);
  /** Sube cuando el plan cambia algo que mueve la cuenta (una cuota nueva): la cuenta se recarga. */
  protected readonly versionCuenta = signal(0);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  protected readonly motivo = signal('');
  protected readonly pin = signal('');

  protected readonly formulario = new FormGroup({
    nombre: texto(true),
    apellido: texto(true),
    celular: texto(true),
    fechaNacimiento: texto(true),
    dni: texto(),
    direccion: texto(),
    objetivo: texto(),
    emergenciaNombre: texto(),
    emergenciaTelefono: texto(),
    responsableNombre: texto(),
    responsableDni: texto(),
    responsableTelefono: texto(),
    responsableEmail: texto(),
    responsableVinculo: texto(),
  });

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected textoEstado(estado: string): string {
    return (
      {
        ACTIVO: 'Activo',
        FICHA_INCOMPLETA: 'Ficha incompleta',
        EN_REVISION: 'En revisión',
        INACTIVO: 'De baja',
      }[estado] ?? estado
    );
  }

  protected async guardar(a: DetalleAlumno): Promise<void> {
    const v = this.formulario.getRawValue();
    const vacio = (s: string) => (s.trim() ? s.trim() : null);
    const ficha: DatosFicha = {
      dni: vacio(v.dni),
      direccion: vacio(v.direccion),
      objetivo: vacio(v.objetivo),
      emergenciaNombre: vacio(v.emergenciaNombre),
      emergenciaTelefono: vacio(v.emergenciaTelefono),
      responsableNombre: vacio(v.responsableNombre),
      responsableDni: vacio(v.responsableDni),
      responsableTelefono: vacio(v.responsableTelefono),
      responsableEmail: vacio(v.responsableEmail),
      responsableVinculo: vacio(v.responsableVinculo),
    };
    await this.hacer(
      () =>
        this.servicio.editar(a.id, {
          nombre: v.nombre,
          apellido: v.apellido,
          celular: v.celular,
          fechaNacimiento: v.fechaNacimiento,
          ficha,
        }),
      'Cambios guardados.',
    );
  }

  protected async guardarPin(a: DetalleAlumno): Promise<void> {
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    try {
      const errores = await this.kiosco.pinDesdeElMostrador(a.id, this.pin());
      if (errores.length) {
        this.errores.set(errores.map((e) => e.replace(/^pin: /, 'PIN: ')));
      } else {
        this.pin.set('');
        this.aviso.set(`PIN del kiosco de ${a.nombre} guardado.`);
      }
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async baja(a: DetalleAlumno): Promise<void> {
    await this.hacer(
      () => this.servicio.darDeBaja(a.id, this.motivo()),
      `${a.nombre} quedó dado/a de baja.`,
    );
  }

  protected async reactivar(a: DetalleAlumno): Promise<void> {
    await this.hacer(() => this.servicio.reactivar(a.id), `${a.nombre} está activo/a otra vez.`);
  }

  private async hacer(accion: () => Promise<Resultado>, exito: string): Promise<void> {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    try {
      const r = await accion();
      if (r.tipo === 'ok') {
        this.aviso.set(exito);
        await this.cargar();
      } else if (r.tipo === 'errores') {
        this.errores.set(r.errores);
      } else if (r.tipo === 'conflicto') {
        this.aviso.set(r.mensaje);
      } else {
        this.aviso.set('No se encontró el alumno.');
      }
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      const a = await this.servicio.ver(this.id);
      this.alumno.set(a);
      this.formulario.setValue({
        nombre: a.nombre,
        apellido: a.apellido,
        celular: a.celular,
        fechaNacimiento: a.fechaNacimiento,
        dni: a.ficha.dni ?? '',
        direccion: a.ficha.direccion ?? '',
        objetivo: a.ficha.objetivo ?? '',
        emergenciaNombre: a.ficha.emergenciaNombre ?? '',
        emergenciaTelefono: a.ficha.emergenciaTelefono ?? '',
        responsableNombre: a.ficha.responsableNombre ?? '',
        responsableDni: a.ficha.responsableDni ?? '',
        responsableTelefono: a.ficha.responsableTelefono ?? '',
        responsableEmail: a.ficha.responsableEmail ?? '',
        responsableVinculo: a.ficha.responsableVinculo ?? '',
      });
    } catch {
      this.aviso.set('No se encontró el alumno.');
    }
  }
}
