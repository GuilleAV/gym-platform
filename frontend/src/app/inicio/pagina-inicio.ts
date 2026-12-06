import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PasoClave } from '../sesion/paso-clave';
import { PasoOlvide } from '../sesion/paso-olvide';
import { PasoRestablecer } from '../sesion/paso-restablecer';
import { SesionService } from '../sesion/sesion.service';
import { InstalarApp } from '../app-instalable/instalar-app';

/**
 * En qué paso está el usuario (ADR-0008): ingresar con contraseña, o recuperar la contraseña
 * (correo → código + contraseña nueva).
 */
type Paso = 'clave' | 'olvide' | 'restablecer';

/**
 * Página de inicio (/): el ingreso y, ya adentro, el saludo con los accesos según el rol.
 * Solo ORQUESTA: cada paso es un componente con su propia lógica.
 */
@Component({
  selector: 'app-pagina-inicio',
  imports: [RouterLink, PasoClave, PasoOlvide, PasoRestablecer, InstalarApp],
  template: `
    @if (sesion.usuario(); as usuario) {
      <section class="tarjeta">
        <p>
          Hola, <strong>{{ usuario.nombre }}</strong>
        </p>
        <p class="secundario">{{ usuario.email }}</p>
        @if (sesion.entrena()) {
          <app-instalar-app />
          <a routerLink="/entrenar">Mi rutina</a>
          <a routerLink="/progreso">Mi progreso</a>
          <a routerLink="/mi-kiosco">Mi PIN del kiosco</a>
        }
        @if (sesion.esPersonal()) {
          <a routerLink="/recepcion">Ir a recepción</a>
          <a routerLink="/alumnos">Alumnos</a>
        }
        @if (sesion.armaRutinas()) {
          <a routerLink="/rutinas">Rutinas</a>
          <a routerLink="/ejercicios">Ejercicios</a>
        }
        @if (sesion.esProfesor()) {
          <a routerLink="/mi-perfil">Mi perfil</a>
        }
        @if (sesion.esAdministrador()) {
          <a routerLink="/profesores">Profesores</a>
          <a routerLink="/kiosco/terminales">Kiosco (tablets)</a>
          <a routerLink="/personal">Personal</a>
        }
        @if (sesion.esDisenador()) {
          <a routerLink="/pagina">Editar la página</a>
          <a routerLink="/fotos">Fotos de la página</a>
        }
        <button type="button" (click)="salir()">Cerrar sesión</button>
      </section>
    } @else {
      @switch (paso()) {
        @case ('olvide') {
          <app-paso-olvide
            [emailInicial]="email()"
            (codigoEnviado)="irA('restablecer', $event)"
            (volver)="irA('clave', $event)"
          />
        }
        @case ('restablecer') {
          <app-paso-restablecer [email]="email()" (volver)="irA('clave')" />
        }
        @default {
          <app-paso-clave [emailInicial]="email()" (olvide)="irA('olvide', $event)" />
        }
      }
    }
  `,
})
export class PaginaInicio {
  protected readonly sesion = inject(SesionService);
  protected readonly paso = signal<Paso>('clave');
  /** El correo viaja entre pasos para no tener que escribirlo dos veces. */
  protected readonly email = signal('');

  protected irA(paso: Paso, email?: string): void {
    if (email !== undefined) {
      this.email.set(email);
    }
    this.paso.set(paso);
  }

  protected async salir(): Promise<void> {
    await this.sesion.salir();
    this.paso.set('clave');
  }
}
