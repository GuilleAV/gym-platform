import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Location } from '@angular/common';
import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { LARGO_MINIMO_CLAVE, SesionService } from '../sesion/sesion.service';

/** Lo que devuelve POST /api/bienvenida/abrir. */
interface Invitado {
  email: string;
  nombre: string;
  gimnasio: string;
}

type Estado = 'abriendo' | 'invalida' | 'eligiendo' | 'error';

/**
 * /bienvenida#t=TOKEN: quien fue invitado al personal (por ejemplo, el primer administrador de un gimnasio nuevo)
 * elige su contraseña y queda adentro (paso 2B).
 *
 * Igual que la invitación del alumno: el token viene en el fragmento (#t=…), que el navegador nunca manda al
 * servidor, y se borra de la barra apenas se lee. El campo de correo oculto (autocomplete="username") le dice
 * al navegador de qué cuenta es la contraseña nueva, para que ofrezca guardarla.
 */
@Component({
  selector: 'app-pagina-bienvenida',
  imports: [ReactiveFormsModule],
  template: `
    @switch (estado()) {
      @case ('abriendo') {
        <p class="secundario">Abriendo tu invitación…</p>
      }
      @case ('invalida') {
        <section class="tarjeta">
          <h2>La invitación no es válida o ya venció</h2>
          <p class="secundario">Pedí que te la vuelvan a enviar.</p>
        </section>
      }
      @case ('error') {
        <section class="tarjeta">
          <h2>No se pudo conectar con el servidor</h2>
          <p class="secundario">Probá abrir de nuevo el enlace del correo.</p>
        </section>
      }
      @case ('eligiendo') {
        <form class="tarjeta" [formGroup]="formulario" (ngSubmit)="aceptar()">
          <h2>Hola, {{ invitado()?.nombre }}</h2>
          <p class="secundario">
            Elegí tu contraseña para entrar a {{ invitado()?.gimnasio }}. Después entrás con
            {{ invitado()?.email }} y esta contraseña.
          </p>
          <input
            type="email"
            name="username"
            autocomplete="username"
            [value]="invitado()?.email"
            readonly
            hidden
          />
          <label>
            Tu contraseña
            <input
              [type]="verClave() ? 'text' : 'password'"
              name="new-password"
              formControlName="clave"
              autocomplete="new-password"
            />
          </label>
          <span class="secundario">Al menos {{ largoMinimo }} caracteres.</span>
          <button type="button" class="secundaria" (click)="verClave.set(!verClave())">
            {{ verClave() ? 'Ocultar contraseña' : 'Mostrar contraseña' }}
          </button>
          @if (error()) {
            <p class="error" role="alert">{{ error() }}</p>
          }
          <button type="submit" [disabled]="!puedeEnviar() || ocupado()">Activar mi cuenta</button>
        </form>
      }
    }
  `,
})
export class PaginaBienvenida implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly ruta = inject(ActivatedRoute);
  private readonly ubicacion = inject(Location);
  private readonly router = inject(Router);
  private readonly sesion = inject(SesionService);

  protected readonly largoMinimo = LARGO_MINIMO_CLAVE;
  protected readonly estado = signal<Estado>('abriendo');
  protected readonly invitado = signal<Invitado | null>(null);
  protected readonly verClave = signal(false);
  protected readonly error = signal('');
  protected readonly ocupado = signal(false);
  protected readonly formulario = new FormGroup({
    clave: new FormControl('', { nonNullable: true }),
  });
  /** La signal del valor: así el botón se habilita apenas la contraseña llega al largo mínimo. */
  private readonly clave = signal('');
  protected readonly puedeEnviar = computed(() => this.clave().length >= LARGO_MINIMO_CLAVE);
  private token = '';
  /**
   * true = la invitación es a una cuenta del panel de la plataforma (un diseñador, ADR-0009 §5): mismos pasos, pero
   * con los endpoints del panel.
   */
  readonly panel = input(false);
  private get base(): string {
    return this.panel() ? '/api/panel/bienvenida' : '/api/bienvenida';
  }

  async ngOnInit(): Promise<void> {
    this.formulario.controls.clave.valueChanges.subscribe((valor) => this.clave.set(valor));
    this.token = new URLSearchParams(this.ruta.snapshot.fragment ?? '').get('t') ?? '';
    this.ubicacion.replaceState('/bienvenida'); // borra el #t=... de la barra y del historial
    if (!this.token) {
      this.estado.set('invalida');
      return;
    }
    try {
      this.invitado.set(
        await firstValueFrom(this.http.post<Invitado>(`${this.base}/abrir`, { token: this.token })),
      );
      this.estado.set('eligiendo');
    } catch (error) {
      this.estado.set(
        error instanceof HttpErrorResponse && error.status === 404 ? 'invalida' : 'error',
      );
    }
  }

  protected async aceptar(): Promise<void> {
    if (!this.puedeEnviar() || this.ocupado()) {
      return;
    }
    this.ocupado.set(true);
    this.error.set('');
    try {
      await firstValueFrom(
        this.http.post<void>(`${this.base}/aceptar`, {
          token: this.token,
          clave: this.formulario.controls.clave.value,
        }),
      );
      if (this.panel()) {
        // Al entrar, el backend cambia el token CSRF: se pide el nuevo y se va al panel.
        await firstValueFrom(this.http.get<void>('/api/panel/sesion/csrf'));
        await this.router.navigateByUrl('/');
        return;
      }
      await this.sesion.alQuedarAdentro();
      await this.router.navigateByUrl('/ingresar'); // la página de inicio la saluda y le muestra "Ir a recepción"
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 400 && error.error?.errores) {
        this.error.set(String(error.error.errores[0] ?? '').replace(/^clave:\s*/, ''));
      } else if (error instanceof HttpErrorResponse && error.status === 404) {
        this.estado.set('invalida');
      } else {
        this.error.set('No se pudo conectar con el servidor. Probá de nuevo.');
      }
    } finally {
      this.ocupado.set(false);
    }
  }
}
