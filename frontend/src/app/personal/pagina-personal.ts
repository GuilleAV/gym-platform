import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Miembro, PersonalService, RolInvitable } from './personal.service';

/**
 * /personal: el administrador ve a su personal, invita gente nueva y reenvía invitaciones (paso 3).
 *
 * Quien es invitado recibe un correo, elige su contraseña en /bienvenida y entra con el rol elegido. Los roles
 * del desplegable vienen del backend: si el superadmin crea un rol nuevo (por ejemplo, Nutricionista), aparece solo.
 */
@Component({
  selector: 'app-pagina-personal',
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <a routerLink="/ingresar" class="volver">Volver</a>

    <section class="tarjeta">
      <h2>Personal</h2>
      @if (miembros().length === 0) {
        <p class="secundario">Cargando…</p>
      } @else {
        <table class="tabla">
          <thead>
            <tr>
              <th>Nombre</th>
              <th>Correo</th>
              <th>Rol</th>
              <th>Invitación</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            @for (m of miembros(); track m.id) {
              <tr>
                <td>{{ m.nombre }}</td>
                <td>{{ m.email }}</td>
                <td>{{ nombresDeRoles(m) }}</td>
                <td>{{ textoInvitacion[m.invitacion] }}</td>
                <td>
                  @if (m.invitacion !== 'ACEPTADA') {
                    <button type="button" class="secundaria" (click)="reenviar(m)">Reenviar</button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      }
      @if (avisoLista()) {
        <p class="aviso" role="status">{{ avisoLista() }}</p>
      }
      @if (errorLista()) {
        <p class="error" role="alert">{{ errorLista() }}</p>
      }
    </section>

    <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="invitar()">
      <h2>Invitar a alguien</h2>
      <label>
        Nombre
        <input name="nombre" formControlName="nombre" />
      </label>
      <label>
        Correo
        <input type="email" name="email" formControlName="email" />
      </label>
      <label>
        Rol
        <select name="rol" formControlName="rol">
          <option value="" disabled>Elegí un rol</option>
          @for (r of roles(); track r.codigo) {
            <option [value]="r.codigo">{{ r.nombre }}</option>
          }
        </select>
      </label>
      <p class="secundario">
        Le llega un correo para elegir su contraseña. El enlace vence a los 3 días; si vence, lo
        reenviás.
      </p>
      @for (e of errores(); track e) {
        <p class="error" role="alert">{{ e }}</p>
      }
      @if (aviso()) {
        <p class="aviso" role="status">{{ aviso() }}</p>
      }
      <button type="submit" [disabled]="formulario.invalid || ocupado()">Invitar</button>
    </form>
  `,
})
export class PaginaPersonal implements OnInit {
  private readonly servicio = inject(PersonalService);

  protected readonly miembros = signal<Miembro[]>([]);
  protected readonly roles = signal<RolInvitable[]>([]);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly avisoLista = signal('');
  protected readonly errorLista = signal('');
  protected readonly ocupado = signal(false);
  protected readonly textoInvitacion: Record<Miembro['invitacion'], string> = {
    ACEPTADA: 'Aceptada',
    PENDIENTE: 'Pendiente',
    VENCIDA: 'Vencida',
  };

  protected readonly formulario = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    rol: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected nombresDeRoles(m: Miembro): string {
    return m.roles
      .map((codigo) => this.roles().find((r) => r.codigo === codigo)?.nombre ?? codigo)
      .join(', ');
  }

  protected async invitar(): Promise<void> {
    if (this.formulario.invalid || this.ocupado()) {
      return;
    }
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    const { nombre, email, rol } = this.formulario.getRawValue();
    try {
      const r = await this.servicio.invitar(email.trim(), nombre.trim(), rol);
      if (r.tipo === 'ok') {
        this.aviso.set(`Listo: le mandamos la invitación a ${email.trim()}.`);
        this.formulario.reset();
        await this.cargar();
      } else {
        this.errores.set(r.errores);
      }
    } catch {
      this.errores.set(['No se pudo enviar la invitación. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async reenviar(m: Miembro): Promise<void> {
    this.avisoLista.set('');
    this.errorLista.set('');
    try {
      const r = await this.servicio.reenviar(m.id);
      if (r.tipo === 'ok') {
        this.avisoLista.set(`Le reenviamos la invitación a ${m.email}.`);
        await this.cargar();
      } else {
        this.errorLista.set(r.mensaje);
      }
    } catch {
      this.errorLista.set('No se pudo reenviar la invitación. Probá de nuevo.');
    }
  }

  private async cargar(): Promise<void> {
    try {
      const personal = await this.servicio.listar();
      this.miembros.set(personal.miembros);
      this.roles.set(personal.roles);
    } catch {
      this.errorLista.set('No se pudo cargar el personal.');
    }
  }
}
