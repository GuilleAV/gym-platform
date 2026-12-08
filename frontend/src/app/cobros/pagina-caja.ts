import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { leerMonto, pesos } from '../planes/planes.service';
import { SesionService } from '../sesion/sesion.service';
import { CobrosService, Turno, sinCampo } from './cobros.service';

/**
 * /caja (recepción y administración, ADR-0018 §8): la caja del turno de cada uno. Se abre con el efectivo inicial,
 * cada cobro en efectivo queda en el turno y al cerrar se cuenta la plata: la diferencia queda registrada. El
 * administrador ve además los últimos turnos de todos.
 */
@Component({
  selector: 'app-pagina-caja',
  imports: [RouterLink],
  styles: `
    .numeros {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(9rem, 1fr));
      gap: 0.75rem;
      margin: 0.75rem 0;
    }
    .numeros div {
      border: 1px solid var(--borde);
      border-radius: 8px;
      padding: 0.6rem;
    }
    .numeros strong {
      display: block;
      font-size: 1.3rem;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      align-items: end;
    }
    table {
      width: 100%;
      border-collapse: collapse;
    }
    th,
    td {
      text-align: left;
      padding: 0.35rem 0.25rem;
      border-bottom: 1px solid var(--borde);
    }
    .num {
      text-align: right;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>
    <section class="tarjeta">
      <h2>Mi caja</h2>
      @if (cargado()) {
        @if (turno(); as t) {
          <p class="secundario">Abierta a las {{ hora(t.abiertaMs) }}.</p>
          <div class="numeros">
            <div>
              Inicial <strong>{{ pesos(t.montoInicial) }}</strong>
            </div>
            <div>
              Efectivo cobrado <strong>{{ pesos(t.efectivoCobrado) }}</strong>
            </div>
            <div>
              Tendría que haber <strong>{{ pesos(t.esperado) }}</strong>
            </div>
          </div>
          @if (t.cobros.length) {
            <table aria-label="Cobros del turno">
              <tbody>
                @for (c of t.cobros; track c.pagoId) {
                  <tr>
                    <td>{{ hora(c.cobradoMs) }}</td>
                    <td>
                      <a [routerLink]="['/alumnos', c.alumnoId]">{{ c.alumno }}</a>
                      @if (c.anulado) {
                        (anulado)
                      }
                    </td>
                    <td class="num">{{ pesos(c.monto) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          } @else {
            <p class="secundario">Todavía no cobraste en efectivo en este turno.</p>
          }
          <form
            class="acciones"
            (submit)="$event.preventDefault(); cerrar()"
            aria-label="Cerrar caja"
            novalidate
          >
            <label
              >Efectivo contado
              <input
                name="contado"
                inputmode="decimal"
                [value]="contado()"
                (input)="contado.set(valor($event))"
            /></label>
            <button type="submit" [disabled]="ocupado()">Cerrar caja</button>
          </form>
        } @else {
          <p class="secundario">
            Abrí tu caja con el efectivo que hay al empezar el turno. Sin caja abierta no se puede
            cobrar en efectivo.
          </p>
          <form
            class="acciones"
            (submit)="$event.preventDefault(); abrir()"
            aria-label="Abrir caja"
            novalidate
          >
            <label
              >Efectivo inicial
              <input
                name="inicial"
                inputmode="decimal"
                [value]="inicial()"
                (input)="inicial.set(valor($event))"
            /></label>
            <button type="submit" [disabled]="ocupado()">Abrir caja</button>
          </form>
        }
      }
      @for (e of errores(); track e) {
        <p class="error" role="alert">{{ e }}</p>
      }
      @if (aviso()) {
        <p class="aviso" role="status">{{ aviso() }}</p>
      }
    </section>

    @if (esAdmin()) {
      <section class="tarjeta">
        <h3>Últimos turnos</h3>
        <table aria-label="Turnos">
          <thead>
            <tr>
              <th scope="col">Apertura</th>
              <th scope="col">Quién</th>
              <th scope="col" class="num">Esperado</th>
              <th scope="col" class="num">Contado</th>
              <th scope="col" class="num">Diferencia</th>
            </tr>
          </thead>
          <tbody>
            @for (t of turnos(); track t.id) {
              <tr>
                <td>{{ fecha(t.abiertaMs) }}</td>
                <td>{{ t.actor }}</td>
                <td class="num">{{ pesos(t.esperado) }}</td>
                <td class="num">{{ t.contado === null ? 'abierta' : pesos(t.contado) }}</td>
                <td class="num">{{ t.diferencia === null ? '' : pesos(t.diferencia) }}</td>
              </tr>
            } @empty {
              <tr>
                <td colspan="5" class="secundario">Todavía no hay turnos.</td>
              </tr>
            }
          </tbody>
        </table>
      </section>
    }
  `,
})
export class PaginaCaja implements OnInit {
  private readonly servicio = inject(CobrosService);
  protected readonly esAdmin = inject(SesionService).esAdministrador;
  protected readonly pesos = pesos;

  protected readonly turno = signal<Turno | null>(null);
  protected readonly turnos = signal<Turno[]>([]);
  protected readonly cargado = signal(false);
  protected readonly inicial = signal('');
  protected readonly contado = signal('');
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected hora(ms: number): string {
    return new Date(ms).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
  }

  protected fecha(ms: number): string {
    return new Date(ms).toLocaleString('es-AR', { dateStyle: 'short', timeStyle: 'short' });
  }

  protected abrir(): Promise<void> {
    return this.hacer(async () => {
      const monto = leerMonto(this.inicial() || '0');
      if (monto === null) {
        this.errores.set(['Escribí el efectivo inicial (puede ser 0).']);
        return;
      }
      const r = await this.servicio.abrirCaja(monto);
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.aviso.set('Caja abierta.');
      this.inicial.set('');
      await this.cargar();
    });
  }

  protected cerrar(): Promise<void> {
    return this.hacer(async () => {
      const monto = leerMonto(this.contado());
      if (monto === null) {
        this.errores.set(['Escribí cuánto efectivo contaste.']);
        return;
      }
      const esperado = this.turno()?.esperado ?? 0;
      const r = await this.servicio.cerrarCaja(monto);
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      const diferencia = Math.round((monto - esperado) * 100) / 100;
      this.aviso.set(
        diferencia === 0
          ? 'Caja cerrada. La cuenta da justo.'
          : `Caja cerrada con una diferencia de ${pesos(diferencia)}. Quedó registrada.`,
      );
      this.contado.set('');
      await this.cargar();
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    try {
      await accion();
    } catch {
      this.errores.set(['No se pudo conectar con el servidor. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    this.turno.set(await this.servicio.miTurno());
    if (this.esAdmin()) {
      this.turnos.set(await this.servicio.turnos());
    }
    this.cargado.set(true);
  }
}
