import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Disenador, PanelService } from './panel.service';

/**
 * Diseñadores de la plataforma (ADR-0009 §5), solo para el superadmin: invitarlos y marcar a qué gimnasios entran.
 * Un diseñador solo ve y entra a los gimnasios que tiene marcados.
 */
@Component({
  selector: 'app-seccion-disenadores',
  imports: [ReactiveFormsModule],
  template: `
    <section class="tarjeta">
      <h2>Diseñadores de la plataforma</h2>
      <p class="secundario">
        Cambian las fotos y los textos de las páginas de los gimnasios que les marques. No ven nada
        más.
      </p>
      @for (d of disenadores(); track d.id) {
        <fieldset class="item">
          <legend>
            <strong>{{ d.nombre }}</strong> · {{ d.email }}
            @if (d.estado === 'INVITADO') {
              <span class="secundario">(todavía no aceptó la invitación)</span>
            }
          </legend>
          @for (g of panel.gimnasios(); track g.id) {
            <label class="en-linea">
              <input
                type="checkbox"
                [checked]="d.gimnasios.includes(g.id)"
                (change)="alternar(d, g.id)"
              />
              {{ g.nombre }}
            </label>
          }
        </fieldset>
      } @empty {
        <p class="secundario">Todavía no hay diseñadores.</p>
      }
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
    </section>

    <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="invitar()">
      <h2>Invitar a un diseñador</h2>
      <label>Nombre <input name="nombreDisenador" formControlName="nombre" /></label>
      <label>Correo <input type="email" name="emailDisenador" formControlName="email" /></label>
      <p class="secundario">
        Le llega un correo para elegir su contraseña. Después le marcás los gimnasios.
      </p>
      @for (e of errores(); track e) {
        <p class="error" role="alert">{{ e }}</p>
      }
      @if (aviso()) {
        <p class="aviso" role="status">{{ aviso() }}</p>
      }
      <button type="submit" [disabled]="formulario.invalid">Invitar</button>
    </form>
  `,
})
export class SeccionDisenadores implements OnInit {
  protected readonly panel = inject(PanelService);
  protected readonly disenadores = signal<Disenador[]>([]);
  protected readonly errores = signal<string[]>([]);
  protected readonly error = signal('');
  protected readonly aviso = signal('');
  protected readonly formulario = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
  });

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected async alternar(disenador: Disenador, gimnasioId: number): Promise<void> {
    const nuevos = disenador.gimnasios.includes(gimnasioId)
      ? disenador.gimnasios.filter((id) => id !== gimnasioId)
      : [...disenador.gimnasios, gimnasioId];
    this.error.set('');
    try {
      await this.panel.asignar(disenador.id, nuevos);
      this.disenadores.update((lista) =>
        lista.map((d) => (d.id === disenador.id ? { ...d, gimnasios: nuevos } : d)),
      );
    } catch {
      this.error.set('No se pudo guardar la asignación. Probá de nuevo.');
      await this.cargar();
    }
  }

  protected async invitar(): Promise<void> {
    const { nombre, email } = this.formulario.getRawValue();
    this.errores.set([]);
    this.aviso.set('');
    try {
      const r = await this.panel.invitarDisenador(email.trim(), nombre.trim());
      if (r.tipo === 'ok') {
        this.aviso.set(`Listo: le mandamos la invitación a ${email.trim()}.`);
        this.formulario.reset();
        await this.cargar();
      } else {
        this.errores.set(r.errores.map((e) => e.replace(/^[a-zA-Z ]+:\s*/, '')));
      }
    } catch {
      this.errores.set(['No se pudo enviar la invitación. Probá de nuevo.']);
    }
  }

  private async cargar(): Promise<void> {
    try {
      this.disenadores.set(await this.panel.disenadores());
    } catch {
      this.error.set('No se pudieron cargar los diseñadores.');
    }
  }
}
