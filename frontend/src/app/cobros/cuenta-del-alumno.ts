import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { fechaCorta, leerMonto, pesos } from '../planes/planes.service';
import { SesionService } from '../sesion/sesion.service';
import {
  Bonificacion,
  CobrosService,
  Cuenta,
  Medio,
  Recibo,
  nuevaClave,
  sinCampo,
} from './cobros.service';

/**
 * La cuenta corriente del alumno y el cobro, dentro de su ficha (ADR-0018). Lo usan la recepción y la administración;
 * anular un cobro y bonificar, solo el administrador (el backend lo verifica igual).
 *
 * <p>Cada cobro lleva una clave única que se genera al preparar el cobro y se conserva hasta que sale bien: si el
 * pedido se repite (doble clic, wifi lento), el servidor registra uno solo.</p>
 */
@Component({
  selector: 'app-cuenta-del-alumno',
  imports: [RouterLink],
  styles: `
    .saldo {
      font-size: 1.6rem;
      font-weight: 600;
      margin: 0.25rem 0 0.75rem;
    }
    .fila {
      display: flex;
      justify-content: space-between;
      gap: 0.75rem;
      flex-wrap: wrap;
      padding: 0.5rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      align-items: end;
    }
    .recibo {
      border: 1px dashed var(--borde);
      border-radius: 8px;
      padding: 0.75rem;
      margin: 0.75rem 0;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      font-size: 0.92rem;
    }
    th,
    td {
      text-align: left;
      padding: 0.35rem 0.25rem;
      border-bottom: 1px solid var(--borde);
    }
    td.num,
    th.num {
      text-align: right;
      white-space: nowrap;
    }
    .etiqueta {
      display: inline-block;
      font-size: 0.8rem;
      padding: 0.05rem 0.45rem;
      border: 1px solid var(--borde);
      border-radius: 999px;
    }
  `,
  template: `
    <section class="tarjeta" aria-labelledby="titulo-cuenta">
      <div class="fila" style="border: none; padding: 0">
        <h3 id="titulo-cuenta">Cuenta corriente</h3>
        <button
          type="button"
          class="secundaria"
          [disabled]="ocupado()"
          (click)="registrarEntrada()"
        >
          Registrar entrada
        </button>
      </div>

      @if (cuenta(); as c) {
        <p class="saldo">{{ textoSaldo(c) }}</p>

        @if (pendientes().length) {
          <h4>Para pagar</h4>
          @for (q of pendientes(); track q.id) {
            <div class="fila">
              <div>
                {{ q.concepto }}
                <span class="etiqueta">{{ q.estado === 'VENCIDA' ? 'Vencida' : 'Pendiente' }}</span>
                <div class="secundario">Vence {{ fechaCorta(q.vence) }}</div>
              </div>
              <div style="text-align: right">
                <strong>{{ pesos(q.aPagarHoy) }}</strong>
                @if (q.recargoHoy > 0) {
                  <div class="secundario">incluye {{ pesos(q.recargoHoy) }} de recargo</div>
                }
              </div>
            </div>
          }
        }

        <form
          class="acciones"
          style="margin-top: 0.75rem"
          (submit)="$event.preventDefault(); cobrar()"
          aria-label="Cobrar"
          novalidate
        >
          <label
            >Medio de pago
            <select name="medio" [value]="medioCodigo()" (change)="elegirMedio(valor($event))">
              @for (m of mediosActivos(); track m.id) {
                <option [value]="m.codigo">{{ m.nombre }}</option>
              }
            </select></label
          >
          <label
            >Monto
            <input
              name="monto"
              inputmode="decimal"
              [value]="monto()"
              (input)="monto.set(valor($event))"
          /></label>
          @if (medio()?.pideReferencia) {
            <label
              >N.° de operación
              <input
                name="referencia"
                maxlength="60"
                [value]="referencia()"
                (input)="referencia.set(valor($event))"
            /></label>
          }
          @if (medio()?.pideCupon) {
            <label
              >Lote
              <input name="lote" maxlength="20" [value]="lote()" (input)="lote.set(valor($event))"
            /></label>
            <label
              >Cupón
              <input
                name="cupon"
                maxlength="20"
                [value]="cupon()"
                (input)="cupon.set(valor($event))"
            /></label>
          }
          @if (medio()?.pideCuotas) {
            <label
              >Cuotas
              <input
                name="cuotasTarjeta"
                type="number"
                min="1"
                max="24"
                [value]="cuotasTarjeta()"
                (input)="cuotasTarjeta.set(valor($event))"
            /></label>
          }
          <button type="submit" [disabled]="ocupado() || !medio()">Cobrar</button>
        </form>
        @if (recargoDelMedio(); as r) {
          <p class="secundario">
            {{ medio()?.nombre }} tiene {{ medio()?.recargoPorcentaje }} % de recargo: se cobran
            {{ pesos(r.total) }}.
          </p>
        }
        @if (medio()?.esEfectivo) {
          <p class="secundario">
            El efectivo entra en tu caja. Si no la abriste, abrila en
            <a routerLink="/caja">Caja</a>.
          </p>
        }

        @for (e of errores(); track e) {
          <p class="error" role="alert">{{ e }}</p>
        }
        @if (aviso()) {
          <p class="aviso" role="status">{{ aviso() }}</p>
        }

        @if (recibo(); as r) {
          <div class="recibo" aria-label="Recibo">
            <strong>Recibo n.° {{ r.pagoId }}</strong> · {{ fechaCorta(r.fecha) }} · {{ r.medio }}
            @if (r.comprobante) {
              ({{ r.comprobante }})
            }
            <table>
              <tbody>
                @for (l of r.lineas; track $index) {
                  <tr>
                    <td>{{ l.descripcion }}</td>
                    <td class="num">{{ pesos(abs(l.importe)) }}</td>
                  </tr>
                }
              </tbody>
            </table>
            <p>
              <strong>Total cobrado: {{ pesos(r.total) }}</strong> · Saldo después:
              {{ textoSaldoNumero(r.saldoDespues) }}
            </p>
          </div>
        }

        @if (c.movimientos.length) {
          <details>
            <summary>Movimientos ({{ c.movimientos.length }})</summary>
            <table aria-label="Movimientos">
              <thead>
                <tr>
                  <th scope="col">Fecha</th>
                  <th scope="col">Concepto</th>
                  <th scope="col" class="num">Debe</th>
                  <th scope="col" class="num">Haber</th>
                  <th scope="col" class="num">Saldo</th>
                </tr>
              </thead>
              <tbody>
                @for (m of c.movimientos; track m.id) {
                  <tr>
                    <td>{{ fechaCorta(m.fecha) }}</td>
                    <td>{{ m.descripcion }}</td>
                    <td class="num">{{ m.debe !== null ? pesos(m.debe) : '' }}</td>
                    <td class="num">{{ m.haber !== null ? pesos(m.haber) : '' }}</td>
                    <td class="num">{{ pesos(m.saldo) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </details>
        }

        @if (c.cobros.length) {
          <details>
            <summary>Cobros ({{ c.cobros.length }})</summary>
            @for (p of c.cobros; track p.id) {
              <div class="fila">
                <div>
                  {{ fechaCorta(p.fecha) }} · {{ p.medio }}
                  @if (p.referencia) {
                    · {{ p.referencia }}
                  }
                  @if (p.anulado) {
                    <span class="etiqueta">Anulado</span>
                  }
                </div>
                <div class="acciones">
                  <strong>{{ pesos(p.monto) }}</strong>
                  <button type="button" class="secundaria" (click)="verRecibo(p.id)">Recibo</button>
                  @if (esAdmin() && !p.anulado) {
                    <button
                      type="button"
                      class="secundaria"
                      [disabled]="ocupado()"
                      (click)="anular(p.id)"
                    >
                      {{ anulando() === p.id ? 'Confirmar anulación' : 'Anular' }}
                    </button>
                  }
                </div>
              </div>
              @if (anulando() === p.id) {
                <label
                  >Motivo de la anulación (obligatorio)
                  <input
                    name="motivoAnulacion"
                    maxlength="200"
                    [value]="motivoAnulacion()"
                    (input)="motivoAnulacion.set(valor($event))"
                /></label>
              }
            }
          </details>
        }

        @if (esAdmin()) {
          <details>
            <summary>Bonificar un mes</summary>
            <p class="secundario">
              Para casos puntuales ("vino a hablar"). Se aplica sola a la cuota de ese mes.
            </p>
            <form
              class="acciones"
              (submit)="$event.preventDefault(); bonificar()"
              aria-label="Bonificar"
              novalidate
            >
              <label
                >Mes
                <input
                  name="periodoBonif"
                  type="month"
                  [value]="periodoBonif()"
                  (input)="periodoBonif.set(valor($event))"
              /></label>
              <label
                >Tipo
                <select
                  name="tipoBonif"
                  [value]="tipoBonif()"
                  (change)="tipoBonif.set(valor($event))"
                >
                  <option value="PORCENTAJE">Porcentaje</option>
                  <option value="MONTO">Monto fijo</option>
                </select></label
              >
              <label
                >Valor
                <input
                  name="valorBonif"
                  inputmode="decimal"
                  [value]="valorBonif()"
                  (input)="valorBonif.set(valor($event))"
              /></label>
              <label
                >Motivo
                <input
                  name="motivoBonif"
                  maxlength="200"
                  [value]="motivoBonif()"
                  (input)="motivoBonif.set(valor($event))"
              /></label>
              <button type="submit" [disabled]="ocupado()">Bonificar</button>
            </form>
            @for (b of bonificaciones(); track b.id) {
              <div class="fila">
                <div>
                  {{ b.periodo }} ·
                  {{ b.tipo === 'PORCENTAJE' ? b.valor + ' %' : pesos(b.valor) }} · {{ b.motivo }}
                </div>
                <div>
                  @if (b.anulada) {
                    <span class="etiqueta">Anulada</span>
                  } @else if (b.aplicada) {
                    <span class="etiqueta">Aplicada</span>
                  } @else {
                    <button type="button" class="secundaria" (click)="anularBonificacion(b)">
                      Anular
                    </button>
                  }
                </div>
              </div>
            }
          </details>
        }
      }
    </section>
  `,
})
export class CuentaDelAlumno {
  private readonly servicio = inject(CobrosService);
  private readonly sesion = inject(SesionService);

  readonly alumnoId = input.required<number>();
  /** Cambia cuando otra parte de la ficha (el plan) movió la cuenta: se recarga. */
  readonly version = input(0);

  protected readonly pesos = pesos;
  protected readonly fechaCorta = fechaCorta;
  protected readonly esAdmin = this.sesion.esAdministrador;

  protected readonly cuenta = signal<Cuenta | null>(null);
  protected readonly medios = signal<Medio[]>([]);
  protected readonly bonificaciones = signal<Bonificacion[]>([]);
  protected readonly recibo = signal<Recibo | null>(null);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  protected readonly medioCodigo = signal('');
  protected readonly monto = signal('');
  protected readonly referencia = signal('');
  protected readonly lote = signal('');
  protected readonly cupon = signal('');
  protected readonly cuotasTarjeta = signal('1');
  /** La clave del cobro en preparación: se renueva solo cuando un cobro sale bien. */
  private clave = nuevaClave();

  protected readonly anulando = signal<number | null>(null);
  protected readonly motivoAnulacion = signal('');

  protected readonly periodoBonif = signal(new Date().toISOString().slice(0, 7));
  protected readonly tipoBonif = signal('PORCENTAJE');
  protected readonly valorBonif = signal('');
  protected readonly motivoBonif = signal('');

  protected readonly mediosActivos = computed(() => this.medios().filter((m) => m.activo));
  protected readonly medio = computed(
    () => this.mediosActivos().find((m) => m.codigo === this.medioCodigo()) ?? null,
  );
  protected readonly pendientes = computed(() =>
    (this.cuenta()?.cuotas ?? []).filter((q) => q.estado !== 'PAGADA'),
  );
  protected readonly recargoDelMedio = computed(() => {
    const m = this.medio();
    const monto = leerMonto(this.monto());
    if (!m || !m.recargoPorcentaje || monto === null) return null;
    const recargo = Math.round(monto * m.recargoPorcentaje) / 100;
    return { total: monto + recargo };
  });

  constructor() {
    // Recarga cuando cambia el alumno o la versión. untracked: lo que lea cargar() (los medios, el rol) no tiene que
    // volver a disparar el effect (si no, cargar los medios provocaría otra carga).
    effect(() => {
      const id = this.alumnoId();
      this.version();
      untracked(() => void this.cargar(id));
    });
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected abs(n: number): number {
    return Math.abs(n);
  }

  protected textoSaldo(c: Cuenta): string {
    return this.textoSaldoNumero(c.saldo);
  }

  protected textoSaldoNumero(saldo: number): string {
    if (saldo > 0) return `Debe ${pesos(saldo)}`;
    if (saldo < 0) return `A favor ${pesos(-saldo)}`;
    return 'Al día';
  }

  protected elegirMedio(codigo: string): void {
    this.medioCodigo.set(codigo);
  }

  protected cobrar(): Promise<void> {
    return this.hacer(async () => {
      const monto = leerMonto(this.monto());
      const m = this.medio();
      if (!m || monto === null || monto <= 0) {
        this.errores.set(['Escribí el monto, por ejemplo 30.000 o 30000,50.']);
        return;
      }
      const r = await this.servicio.cobrar(this.alumnoId(), {
        medio: m.codigo,
        monto,
        referencia: m.pideReferencia ? this.referencia().trim() || null : null,
        lote: m.pideCupon ? this.lote().trim() || null : null,
        cupon: m.pideCupon ? this.cupon().trim() || null : null,
        cuotasTarjeta: m.pideCuotas ? Number(this.cuotasTarjeta()) || 1 : null,
        claveIdempotencia: this.clave,
      });
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.clave = nuevaClave();
      this.recibo.set(r.valor);
      this.aviso.set(`Listo: se cobraron ${pesos(r.valor.total)}.`);
      this.referencia.set('');
      this.lote.set('');
      this.cupon.set('');
      await this.cargar(this.alumnoId());
    });
  }

  protected async verRecibo(pagoId: number): Promise<void> {
    this.recibo.set(await this.servicio.recibo(this.alumnoId(), pagoId));
  }

  protected anular(pagoId: number): Promise<void> {
    if (this.anulando() !== pagoId) {
      this.anulando.set(pagoId);
      this.motivoAnulacion.set('');
      return Promise.resolve();
    }
    return this.hacer(async () => {
      const r = await this.servicio.anular(this.alumnoId(), pagoId, this.motivoAnulacion().trim());
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.anulando.set(null);
      this.aviso.set('El cobro quedó anulado: la deuda volvió a la cuenta.');
      await this.cargar(this.alumnoId());
    });
  }

  protected bonificar(): Promise<void> {
    return this.hacer(async () => {
      const valor = leerMonto(this.valorBonif());
      if (valor === null) {
        this.errores.set(['Escribí el valor de la bonificación.']);
        return;
      }
      const r = await this.servicio.bonificar(this.alumnoId(), {
        periodo: this.periodoBonif(),
        tipo: this.tipoBonif(),
        valor,
        motivo: this.motivoBonif().trim(),
      });
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.valorBonif.set('');
      this.motivoBonif.set('');
      this.aviso.set('Bonificación cargada.');
      await this.cargar(this.alumnoId());
    });
  }

  protected anularBonificacion(b: Bonificacion): Promise<void> {
    return this.hacer(async () => {
      const r = await this.servicio.anularBonificacion(this.alumnoId(), b.id);
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.aviso.set('Bonificación anulada.');
      await this.cargar(this.alumnoId());
    });
  }

  protected registrarEntrada(): Promise<void> {
    return this.hacer(async () => {
      const r = await this.servicio.registrarEntrada(this.alumnoId());
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.aviso.set(
        r.valor.debeVencida
          ? 'Entrada registrada. Ojo: debe una cuota vencida.'
          : 'Entrada registrada.',
      );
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

  private async cargar(alumnoId: number): Promise<void> {
    const [cuenta, medios, bonificaciones] = await Promise.all([
      this.servicio.cuenta(alumnoId),
      this.medios().length ? Promise.resolve(this.medios()) : this.servicio.medios(),
      this.esAdmin() ? this.servicio.bonificaciones(alumnoId) : Promise.resolve([]),
    ]);
    this.cuenta.set(cuenta);
    this.medios.set(medios);
    this.bonificaciones.set(bonificaciones);
    if (!this.medioCodigo() && this.mediosActivos().length) {
      this.medioCodigo.set(this.mediosActivos()[0].codigo);
    }
    // El monto sugerido: lo que cancela todo hoy.
    this.monto.set(cuenta.aPagarHoy > 0 ? String(cuenta.aPagarHoy).replace('.', ',') : '');
  }
}
