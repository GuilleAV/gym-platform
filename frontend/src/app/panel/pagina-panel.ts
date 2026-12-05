import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { textoDeEspera } from '../sesion/texto-de-espera';
import { PanelService, sugerirSlug } from './panel.service';
import { SeccionDisenadores } from './seccion-disenadores';

/**
 * El panel de la plataforma (ADR-0003), en el dominio del panel (admin.localhost en desarrollo).
 *
 * Sin sesión muestra el ingreso del superadmin; con sesión, la lista de gimnasios y "Nuevo gimnasio".
 * Lo que se muestra acá es comodidad: la seguridad real la pone el backend (rol SUPERADMIN en cada pedido).
 */
@Component({
  selector: 'app-pagina-panel',
  imports: [ReactiveFormsModule, SeccionDisenadores],
  template: `
    @if (cargando()) {
      <p class="secundario">Cargando…</p>
    } @else if (!panel.superadmin()) {
      <form class="tarjeta" [formGroup]="ingreso" (ngSubmit)="ingresar()">
        <h2>Panel de la plataforma</h2>
        <label>
          Correo
          <input type="email" name="email" formControlName="email" autocomplete="username" />
        </label>
        <label>
          Contraseña
          <input
            type="password"
            name="password"
            formControlName="clave"
            autocomplete="current-password"
          />
        </label>
        @if (errorIngreso()) {
          <p class="error" role="alert">{{ errorIngreso() }}</p>
        }
        <button type="submit" [disabled]="ingreso.invalid || ocupado()">Ingresar</button>
      </form>
    } @else {
      <section class="tarjeta">
        <p>
          Hola, <strong>{{ panel.superadmin()?.nombre }}</strong>
        </p>
        <button type="button" class="secundaria" (click)="salir()">Cerrar sesión</button>
      </section>

      <section class="tarjeta">
        <h2>{{ panel.esDisenador() ? 'Tus gimnasios' : 'Gimnasios' }}</h2>
        @if (panel.esDisenador()) {
          <p class="secundario">Tocá "Entrar" para diseñar la página de cada uno.</p>
        }
        @if (panel.gimnasios().length === 0) {
          <p class="secundario">Todavía no hay gimnasios.</p>
        } @else {
          <table class="tabla">
            <thead>
              <tr>
                <th>Nombre</th>
                <th>Identificador</th>
                <th>Dominio</th>
                <th>Estado</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              @for (g of panel.gimnasios(); track g.id) {
                <tr>
                  <td>{{ g.nombre }}</td>
                  <td class="monoespaciado">{{ g.slug }}</td>
                  <td class="monoespaciado">{{ g.dominios.join(', ') }}</td>
                  <td>{{ g.estado }}</td>
                  <td>
                    @if (g.estado === 'ACTIVO') {
                      <button type="button" class="secundaria" (click)="entrar(g.id)">
                        Entrar
                      </button>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        }
        @if (errorEntrar()) {
          <p class="error" role="alert">{{ errorEntrar() }}</p>
        }
      </section>

      @if (!panel.esDisenador()) {
        <form class="tarjeta" [formGroup]="nuevo" (ngSubmit)="crear()">
          <h2>Nuevo gimnasio</h2>
          <label>
            Nombre
            <input name="nombre" formControlName="nombre" (input)="alCambiarNombre()" />
          </label>
          <label>
            Identificador
            <input name="slug" formControlName="slug" (input)="slugTocado = true" />
            <span class="secundario"
              >Minúsculas, números y guiones. Va en la base y no se cambia.</span
            >
          </label>
          <label>
            Dominio
            <input name="dominio" formControlName="dominio" placeholder="gym-sur.localhost" />
          </label>
          <label>
            Correo del primer administrador
            <input type="email" name="emailAdministrador" formControlName="emailAdministrador" />
          </label>
          <label>
            Nombre del primer administrador
            <input name="nombreAdministrador" formControlName="nombreAdministrador" />
          </label>
          <p class="secundario">
            Le mandamos un correo con un enlace para que elija su contraseña. Nadie más la conoce.
          </p>
          @for (e of errores(); track e) {
            <p class="error" role="alert">{{ e }}</p>
          }
          @if (aviso()) {
            <p class="aviso" role="status">{{ aviso() }}</p>
          }
          <button type="submit" [disabled]="nuevo.invalid || ocupado()">Crear gimnasio</button>
        </form>

        <app-seccion-disenadores />
      }
    }
  `,
})
export class PaginaPanel implements OnInit {
  protected readonly panel = inject(PanelService);

  protected readonly cargando = signal(true);
  protected readonly ocupado = signal(false);
  protected readonly errorIngreso = signal('');
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly errorEntrar = signal('');
  /** Si el superadmin escribió el identificador a mano, ya no se lo pisamos con la sugerencia. */
  protected slugTocado = false;

  protected readonly ingreso = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    clave: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  protected readonly nuevo = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    slug: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    dominio: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    emailAdministrador: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    nombreAdministrador: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required],
    }),
  });

  async ngOnInit(): Promise<void> {
    try {
      await this.panel.cargar();
    } finally {
      this.cargando.set(false);
    }
  }

  protected alCambiarNombre(): void {
    if (!this.slugTocado) {
      this.nuevo.controls.slug.setValue(sugerirSlug(this.nuevo.controls.nombre.value));
    }
  }

  protected async ingresar(): Promise<void> {
    if (this.ingreso.invalid || this.ocupado()) {
      return;
    }
    this.ocupado.set(true);
    this.errorIngreso.set('');
    const { email, clave } = this.ingreso.getRawValue();
    try {
      const r = await this.panel.ingresar(email.trim(), clave);
      if (r.tipo === 'invalido') {
        this.errorIngreso.set('Correo o contraseña incorrectos');
      } else if (r.tipo === 'bloqueado') {
        this.errorIngreso.set(
          `Demasiados intentos fallidos. Probá de nuevo en ${textoDeEspera(r.segundos)}.`,
        );
      } else {
        this.ingreso.reset();
      }
    } catch {
      this.errorIngreso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  /** "Entrar a Gym X": el navegador se va al dominio del gimnasio con un pase de 60 segundos. */
  protected async entrar(gimnasioId: number): Promise<void> {
    this.errorEntrar.set('');
    try {
      if (!(await this.panel.entrar(gimnasioId))) {
        this.errorEntrar.set('Ese gimnasio no existe o no está activo.');
      }
    } catch {
      this.errorEntrar.set('No se pudo entrar al gimnasio. Probá de nuevo.');
    }
  }

  protected async salir(): Promise<void> {
    await this.panel.salir();
  }

  protected async crear(): Promise<void> {
    if (this.nuevo.invalid || this.ocupado()) {
      return;
    }
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    const pedido = this.nuevo.getRawValue();
    try {
      const r = await this.panel.crear({
        ...pedido,
        dominio: pedido.dominio.trim(),
        emailAdministrador: pedido.emailAdministrador.trim(),
      });
      if (r.tipo === 'ok') {
        this.aviso.set(
          `Listo: creamos ${pedido.nombre} (${r.url}) y le mandamos la invitación a ${pedido.emailAdministrador.trim()}.`,
        );
        this.nuevo.reset();
        this.slugTocado = false;
      } else {
        this.errores.set(r.errores);
      }
    } catch {
      this.errores.set(['No se pudo crear el gimnasio. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }
}
