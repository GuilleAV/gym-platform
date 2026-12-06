import {
  Component,
  DestroyRef,
  OnInit,
  PLATFORM_ID,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { isPlatformBrowser } from '@angular/common';
import { FuenteDeEntrenamiento, MiHoy } from '../entrenamiento/mi-entrenamiento.service';
import { PantallaSesion } from '../entrenamiento/sesion-entrenamiento';
import { SesionService } from '../sesion/sesion.service';
import { KioscoService, Tablero, Tarjeta } from './kiosco.service';
import { TecladoPin } from './teclado-pin';

/** Cada cuánto se actualiza el tablero (RUT-06). */
export const REFRESCO_TABLERO_MS = 10_000;
/** La pantalla del alumno se cierra un poco antes que la autorización del servidor (2 min): nunca queda "abierta" sin servir. */
export const INACTIVIDAD_MS = 110_000;

type Modal = { tipo: 'entrada' } | { tipo: 'abrir'; tarjeta: Tarjeta | null };

/**
 * /kiosco: la tablet del gimnasio (ADR-0016). Sin sesión de usuario: la tablet está enrolada (su cookie) y cada
 * alumno se identifica con su PIN.
 *
 * - Tablero: cuántos hay entrenando y las tarjetas de quienes aceptaron aparecer (solo su alias).
 * - "Entré": DNI + PIN → asistencia.
 * - Tocar una tarjeta (o "Ver mi rutina" con el DNI) + PIN → su rutina y sus series, con la misma pantalla que el
 *   celular. Se cierra sola a los 2 minutos sin tocar nada.
 */
@Component({
  selector: 'app-pagina-kiosco',
  imports: [TecladoPin, PantallaSesion],
  styles: `
    :host {
      display: block;
      min-height: 100vh;
      padding: 1.5rem;
      background: #0f172a;
      color: #f8fafc;
    }
    .claro {
      background: #fff;
      color: #111827;
      border-radius: 16px;
      padding: 1.25rem;
      max-width: 48rem;
      margin: 0 auto;
    }
    .encabezado {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      flex-wrap: wrap;
    }
    .acciones {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
    }
    .acciones button {
      font-size: 1.25rem;
      padding: 0.9rem 1.4rem;
    }
    .tarjetas {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(10rem, 1fr));
      gap: 0.75rem;
      margin-top: 1.5rem;
    }
    .tarjeta-alumno {
      background: #1e293b;
      color: #f8fafc;
      border: 1px solid #334155;
      border-radius: 12px;
      padding: 1rem;
      font-size: 1.2rem;
      text-align: left;
    }
    .tarjeta-alumno small {
      display: block;
      color: #94a3b8;
      font-size: 0.85rem;
    }
    .capa {
      position: fixed;
      inset: 0;
      background: rgb(15 23 42 / 85%);
      display: grid;
      place-items: center;
      padding: 1rem;
      z-index: 5;
    }
    .mensaje {
      font-size: 1.3rem;
      margin-top: 1rem;
    }
    .dia {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 0.6rem 0;
      border-bottom: 1px solid #e4e7ec;
    }
  `,
  template: `
    @switch (estado()) {
      @case ('cargando') {
        <p>Cargando…</p>
      }
      @case ('enrolar') {
        <form class="claro" (submit)="$event.preventDefault(); enrolar()">
          <h1>Autorizar esta tablet como kiosco</h1>
          <p>
            Pedile a la administración un código en <strong>Kiosco → Terminales</strong> y escribilo
            acá. Vence a los 10 minutos y sirve una sola vez.
          </p>
          <label
            >Código
            <input
              name="codigo"
              autocomplete="off"
              autocapitalize="characters"
              maxlength="9"
              [value]="codigo()"
              (input)="codigo.set(valor($event))"
          /></label>
          <button type="submit" [disabled]="codigo().trim().length < 8 || ocupado()">
            Autorizar
          </button>
          @if (mensaje()) {
            <p role="alert">{{ mensaje() }}</p>
          }
        </form>
      }
      @case ('tablero') {
        <div class="encabezado">
          <div>
            <h1>{{ sesion.gimnasio()?.nombre }}</h1>
            <p>
              {{ tablero()?.presentes ?? 0 }}
              {{ tablero()?.presentes === 1 ? 'persona entrenando' : 'personas entrenando' }}
            </p>
          </div>
          <div class="acciones">
            <button type="button" (click)="abrirModal({ tipo: 'entrada' })">👋 Entré</button>
            <button
              type="button"
              class="secundaria"
              (click)="abrirModal({ tipo: 'abrir', tarjeta: null })"
            >
              Ver mi rutina
            </button>
          </div>
        </div>
        @if (mensaje()) {
          <p class="mensaje" role="status">{{ mensaje() }}</p>
        }
        <div class="tarjetas">
          @for (t of tablero()?.tarjetas ?? []; track t.id) {
            <button
              type="button"
              class="tarjeta-alumno"
              (click)="abrirModal({ tipo: 'abrir', tarjeta: t })"
            >
              {{ t.alias }}
              <small>desde las {{ hora(t.desdeMs) }}</small>
            </button>
          }
        </div>
      }
      @case ('alumno') {
        <div class="claro">
          <div class="encabezado">
            <h2>Hola, {{ alumno()?.nombre }}</h2>
            <div class="acciones">
              <button type="button" class="secundaria" (click)="salir()">Me voy</button>
              <button type="button" (click)="cerrarAlumno('')">Cerrar</button>
            </div>
          </div>
          @if (sesionId(); as id) {
            <app-sesion-entrenamiento
              [fuente]="fuente!"
              [sesionId]="id"
              (terminada)="alTerminar()"
            />
          } @else if (hoy(); as h) {
            @if (h.sesionEnCurso) {
              <p>
                <button type="button" (click)="sesionId.set(h.sesionEnCurso)">
                  Seguir con el entrenamiento de hoy
                </button>
              </p>
            }
            @for (r of h.rutinas; track r.id) {
              <h3>{{ r.nombre }}</h3>
              @for (d of r.publicada?.dias ?? []; track d.id) {
                <div class="dia">
                  <span>{{ d.nombre }} · {{ d.ejercicios.length }} ejercicios</span>
                  <button type="button" (click)="empezar(d.id)">Empezar</button>
                </div>
              }
            } @empty {
              <p>Todavía no tenés una rutina publicada. Pedísela a tu profesor.</p>
            }
          }
          <p class="secundario">Por seguridad, se cierra sola si no tocás nada por 2 minutos.</p>
        </div>
      }
    }

    @if (modal(); as m) {
      <div class="capa">
        <app-teclado-pin
          [titulo]="
            m.tipo === 'entrada'
              ? 'Marcar mi entrada'
              : m.tarjeta
                ? m.tarjeta.alias
                : 'Ver mi rutina'
          "
          [pideDni]="m.tipo === 'entrada' || !m.tarjeta"
          [error]="errorPin()"
          [ocupado]="ocupado()"
          (listo)="conPin(m, $event)"
          (cancelar)="cerrarModal()"
        />
      </div>
    }
  `,
})
export class PaginaKiosco implements OnInit {
  private readonly kiosco = inject(KioscoService);
  protected readonly sesion = inject(SesionService);
  private readonly enNavegador = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly teclado = viewChild(TecladoPin);

  protected readonly estado = signal<'cargando' | 'enrolar' | 'tablero' | 'alumno'>('cargando');
  protected readonly tablero = signal<Tablero | null>(null);
  protected readonly modal = signal<Modal | null>(null);
  protected readonly errorPin = signal('');
  protected readonly mensaje = signal('');
  protected readonly ocupado = signal(false);
  protected readonly codigo = signal('');
  protected readonly alumno = signal<{ nombre: string; autorizacion: string } | null>(null);
  protected readonly hoy = signal<MiHoy | null>(null);
  protected readonly sesionId = signal<number | null>(null);
  protected fuente: FuenteDeEntrenamiento | null = null;

  private ultimaActividad = Date.now();
  private relojes: ReturnType<typeof setInterval>[] = [];
  private borrarMensaje: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.relojes.forEach(clearInterval);
      if (this.borrarMensaje) clearTimeout(this.borrarMensaje);
      if (this.enNavegador) {
        document.removeEventListener('pointerdown', this.alTocar);
        document.removeEventListener('keydown', this.alTocar);
      }
      const a = this.alumno();
      if (a) void this.kiosco.cerrar(a.autorizacion);
    });
  }

  async ngOnInit(): Promise<void> {
    if (!this.enNavegador) return;
    document.addEventListener('pointerdown', this.alTocar);
    document.addEventListener('keydown', this.alTocar);
    this.relojes.push(setInterval(() => void this.actualizarTablero(), REFRESCO_TABLERO_MS));
    this.relojes.push(setInterval(() => this.vigilarInactividad(), 5000));
    await this.arrancar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected hora(ms: number): string {
    return new Date(ms).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
  }

  protected async enrolar(): Promise<void> {
    this.ocupado.set(true);
    try {
      if (await this.kiosco.enrolar(this.codigo())) {
        this.codigo.set('');
        await this.arrancar();
      } else {
        this.mensaje.set('El código no sirve: puede que haya vencido o que ya se haya usado.');
      }
    } catch {
      this.mensaje.set('No se pudo conectar con el servidor.');
    } finally {
      this.ocupado.set(false);
    }
  }

  protected abrirModal(modal: Modal): void {
    this.errorPin.set('');
    this.modal.set(modal);
  }

  protected cerrarModal(): void {
    this.modal.set(null);
  }

  protected async conPin(modal: Modal, datos: { dni: string; pin: string }): Promise<void> {
    this.ocupado.set(true);
    this.errorPin.set('');
    try {
      if (modal.tipo === 'entrada') {
        const r = await this.kiosco.entrada(datos.dni, datos.pin);
        if (r.tipo === 'ok') {
          this.modal.set(null);
          this.avisar(`¡Hola, ${r.nombre}! Ya marcaste tu entrada. Buen entrenamiento 💪`);
          await this.actualizarTablero();
        } else {
          this.fallo(r.mensaje);
        }
        return;
      }
      const r = await this.kiosco.abrir(
        modal.tarjeta ? { tarjeta: modal.tarjeta.id } : { dni: datos.dni },
        datos.pin,
      );
      if (r.tipo === 'ok' && r.autorizacion) {
        this.modal.set(null);
        await this.abrirAlumno(r.nombre, r.autorizacion);
      } else if (r.tipo !== 'ok') {
        this.fallo(r.mensaje);
      }
    } catch (error) {
      await this.siSeDesautorizo(error);
      this.fallo('No se pudo conectar con el servidor.');
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async empezar(diaId: number): Promise<void> {
    const a = this.alumno();
    if (!a) return;
    try {
      this.sesionId.set(await this.kiosco.empezar(a.autorizacion, diaId));
    } catch {
      await this.cerrarAlumno('Se cerró por seguridad. Volvé a poner tu PIN.');
    }
  }

  protected async alTerminar(): Promise<void> {
    await this.cerrarAlumno('¡Bien ahí! Entrenamiento guardado.');
  }

  protected async salir(): Promise<void> {
    const a = this.alumno();
    if (!a) return;
    try {
      await this.kiosco.salir(a.autorizacion);
      this.alumno.set(null);
      this.volverAlTablero(`¡Hasta la próxima, ${a.nombre}!`);
    } catch {
      await this.cerrarAlumno('');
    }
  }

  protected async cerrarAlumno(mensaje: string): Promise<void> {
    const a = this.alumno();
    this.alumno.set(null);
    if (a) await this.kiosco.cerrar(a.autorizacion);
    this.volverAlTablero(mensaje);
  }

  private async abrirAlumno(nombre: string, autorizacion: string): Promise<void> {
    this.alumno.set({ nombre, autorizacion });
    this.fuente = this.kiosco.fuente(
      autorizacion,
      () => void this.cerrarAlumno('Se cerró por seguridad. Volvé a poner tu PIN.'),
    );
    this.sesionId.set(null);
    this.hoy.set(null);
    this.ultimaActividad = Date.now();
    this.estado.set('alumno');
    try {
      this.hoy.set(await this.kiosco.hoy(autorizacion));
    } catch {
      await this.cerrarAlumno('Se cerró por seguridad. Volvé a poner tu PIN.');
    }
  }

  private volverAlTablero(mensaje: string): void {
    this.sesionId.set(null);
    this.hoy.set(null);
    this.fuente = null;
    this.estado.set('tablero');
    if (mensaje) this.avisar(mensaje);
    void this.actualizarTablero();
  }

  private async arrancar(): Promise<void> {
    try {
      const nombre = await this.kiosco.terminal();
      if (nombre === null) {
        this.estado.set('enrolar');
        return;
      }
      this.estado.set('tablero');
      await this.actualizarTablero();
    } catch {
      this.mensaje.set('No se pudo conectar con el servidor. Reintentando…');
    }
  }

  private async actualizarTablero(): Promise<void> {
    if (this.estado() !== 'tablero') return;
    try {
      this.tablero.set(await this.kiosco.tablero());
    } catch (error) {
      await this.siSeDesautorizo(error);
    }
  }

  /** Si la revocaron desde la administración, vuelve a la pantalla de autorizar. */
  private async siSeDesautorizo(error: unknown): Promise<void> {
    if ((error as { status?: number })?.status === 401 && (await this.kiosco.terminal()) === null) {
      this.modal.set(null);
      this.alumno.set(null);
      this.estado.set('enrolar');
    }
  }

  private vigilarInactividad(): void {
    const quieto = Date.now() - this.ultimaActividad;
    if (this.estado() === 'alumno' && quieto > INACTIVIDAD_MS) {
      void this.cerrarAlumno('Se cerró por inactividad.');
    } else if (this.modal() && quieto > 60_000) {
      this.modal.set(null);
    }
  }

  private fallo(mensaje: string): void {
    this.errorPin.set(mensaje);
    this.teclado()?.limpiarPin();
  }

  private avisar(mensaje: string): void {
    this.mensaje.set(mensaje);
    if (this.borrarMensaje) clearTimeout(this.borrarMensaje);
    this.borrarMensaje = setTimeout(() => this.mensaje.set(''), 6000);
  }

  private readonly alTocar = () => {
    this.ultimaActividad = Date.now();
  };
}
