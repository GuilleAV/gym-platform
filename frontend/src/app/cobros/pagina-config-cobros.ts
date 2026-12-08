import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CobrosService, Medio, ParametrosCobro, Tramo, sinCampo } from './cobros.service';

/**
 * /cobros (solo administrador, ADR-0018 §10): los parámetros de cobro del gimnasio y los medios de pago. Todo es
 * configurable sin tocar código: vencimiento, recargo escalonado, ingreso tardío, bloqueo por deuda y recargo por
 * medio (ej. crédito).
 */
@Component({
  selector: 'app-pagina-config-cobros',
  imports: [RouterLink],
  styles: `
    .grilla {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(13rem, 1fr));
      gap: 0 1rem;
    }
    .tramo {
      display: flex;
      gap: 0.5rem;
      align-items: end;
      flex-wrap: wrap;
    }
    .medio {
      display: flex;
      gap: 1rem;
      align-items: end;
      flex-wrap: wrap;
      padding: 0.5rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .medio strong {
      min-width: 11rem;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>
    @if (parametros(); as p) {
      <form
        class="tarjeta"
        (submit)="$event.preventDefault(); guardar()"
        aria-label="Parámetros de cobro"
        novalidate
      >
        <h2>Cobros</h2>
        <div class="grilla">
          <label
            >Día en que se generan las cuotas
            <input
              name="diaGeneracion"
              type="number"
              min="1"
              max="28"
              [value]="p.diaGeneracion"
              (input)="cambiar('diaGeneracion', numero($event))"
          /></label>
          <label
            >Día de vencimiento
            <input
              name="diaVencimiento"
              type="number"
              min="1"
              max="28"
              [value]="p.diaVencimiento"
              (input)="cambiar('diaVencimiento', numero($event))"
          /></label>
          <label
            >Ingreso tardío: desde el día (0 = no se usa)
            <input
              name="diaCorte"
              type="number"
              min="0"
              max="31"
              [value]="p.diaCorteIngresoTardio"
              (input)="cambiar('diaCorteIngresoTardio', numero($event))"
          /></label>
        </div>
        <p class="secundario">
          Ingreso tardío: un alumno NUEVO que empieza a partir de ese día no paga ese mes.
        </p>

        <h3>Recargo por pagar después del vencimiento</h3>
        <p class="secundario">
          Solo se cobra si el alumno vino al gimnasio después del vencimiento. Se aplica el último
          tramo que ya llegó.
        </p>
        @for (t of p.recargoTramos; track $index; let i = $index) {
          <div class="tramo">
            <label
              >Desde el día
              <input
                [attr.name]="'tramoDia' + i"
                type="number"
                min="1"
                max="31"
                [value]="t.dia"
                (input)="cambiarTramo(i, { dia: numero($event) })"
            /></label>
            <label
              >Tipo
              <select
                [attr.name]="'tramoTipo' + i"
                [value]="t.tipo"
                (change)="
                  cambiarTramo(i, { tipo: texto($event) === 'MONTO' ? 'MONTO' : 'PORCENTAJE' })
                "
              >
                <option value="PORCENTAJE">Porcentaje</option>
                <option value="MONTO">Monto fijo</option>
              </select></label
            >
            <label
              >Valor
              <input
                [attr.name]="'tramoValor' + i"
                inputmode="decimal"
                [value]="t.valor"
                (input)="cambiarTramo(i, { valor: numero($event) })"
            /></label>
            <button type="button" class="secundaria" (click)="quitarTramo(i)">Quitar</button>
          </div>
        }
        <button type="button" class="secundaria" (click)="agregarTramo()">Agregar tramo</button>

        <h3>Entrada al gimnasio</h3>
        <label
          ><input
            type="checkbox"
            name="bloquear"
            [checked]="p.bloquearPorDeuda"
            (change)="cambiar('bloquearPorDeuda', marcado($event))"
          />
          El kiosco no deja entrar a quien debe una cuota vencida</label
        >
        <label
          >Días de tolerancia después del vencimiento
          <input
            name="tolerancia"
            type="number"
            min="0"
            max="60"
            [value]="p.diasTolerancia"
            (input)="cambiar('diasTolerancia', numero($event))"
        /></label>

        @for (e of errores(); track e) {
          <p class="error" role="alert">{{ e }}</p>
        }
        <button type="submit" [disabled]="ocupado()">Guardar</button>
      </form>
    }

    <section class="tarjeta">
      <h3>Medios de pago</h3>
      @for (m of medios(); track m.id) {
        <div class="medio">
          <strong>{{ m.nombre }}</strong>
          <label
            ><input
              type="checkbox"
              [attr.name]="'activo' + m.codigo"
              [checked]="m.activo"
              (change)="guardarMedio(m, marcado($event), m.recargoPorcentaje)"
            />
            Habilitado</label
          >
          <label
            >Recargo %
            <input
              [attr.name]="'recargo' + m.codigo"
              inputmode="decimal"
              [value]="m.recargoPorcentaje"
              (change)="guardarMedio(m, m.activo, numero($event))"
          /></label>
        </div>
      }
    </section>

    <section class="tarjeta">
      <h3>Cuotas del mes</h3>
      <p class="secundario">
        Se generan solas todas las madrugadas desde el día configurado. Si querés, podés generarlas
        ahora (no se duplican).
      </p>
      <button type="button" [disabled]="ocupado()" (click)="generar()">Generar cuotas ahora</button>
    </section>

    @if (aviso()) {
      <p class="aviso" role="status">{{ aviso() }}</p>
    }
  `,
})
export class PaginaConfigCobros implements OnInit {
  private readonly servicio = inject(CobrosService);
  protected readonly parametros = signal<ParametrosCobro | null>(null);
  protected readonly medios = signal<Medio[]>([]);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  async ngOnInit(): Promise<void> {
    const [parametros, medios] = await Promise.all([
      this.servicio.configuracion(),
      this.servicio.medios(),
    ]);
    this.parametros.set(parametros);
    this.medios.set(medios);
  }

  protected numero(evento: Event): number {
    return Number(String((evento.target as HTMLInputElement).value).replace(',', '.'));
  }

  protected texto(evento: Event): string {
    return (evento.target as HTMLSelectElement).value;
  }

  protected marcado(evento: Event): boolean {
    return (evento.target as HTMLInputElement).checked;
  }

  protected cambiar<K extends keyof ParametrosCobro>(campo: K, valor: ParametrosCobro[K]): void {
    this.parametros.update((p) => (p ? { ...p, [campo]: valor } : p));
  }

  protected cambiarTramo(indice: number, cambio: Partial<Tramo>): void {
    this.parametros.update((p) =>
      p
        ? {
            ...p,
            recargoTramos: p.recargoTramos.map((t, i) => (i === indice ? { ...t, ...cambio } : t)),
          }
        : p,
    );
  }

  protected agregarTramo(): void {
    this.parametros.update((p) => {
      if (!p) return p;
      const ultimo = p.recargoTramos.at(-1)?.dia ?? p.diaVencimiento;
      return {
        ...p,
        recargoTramos: [
          ...p.recargoTramos,
          { dia: Math.min(ultimo + 5, 31), tipo: 'PORCENTAJE', valor: 10 },
        ],
      };
    });
  }

  protected quitarTramo(indice: number): void {
    this.parametros.update((p) =>
      p ? { ...p, recargoTramos: p.recargoTramos.filter((_, i) => i !== indice) } : p,
    );
  }

  protected guardar(): Promise<void> {
    return this.hacer(async () => {
      const p = this.parametros();
      if (!p) return;
      const r = await this.servicio.guardarConfiguracion(p);
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.aviso.set('Listo: se guardaron los parámetros de cobro.');
    });
  }

  protected guardarMedio(m: Medio, activo: boolean, recargo: number): Promise<void> {
    return this.hacer(async () => {
      const r = await this.servicio.configurarMedio(m.id, activo, recargo);
      if (r.tipo === 'errores') {
        this.errores.set(r.errores.map(sinCampo));
        return;
      }
      this.medios.set(await this.servicio.medios());
      this.aviso.set(`Listo: ${m.nombre} actualizado.`);
    });
  }

  protected generar(): Promise<void> {
    return this.hacer(async () => {
      const { creadas } = await this.servicio.generarCuotas();
      this.aviso.set(
        creadas === 0
          ? 'No faltaba generar ninguna cuota.'
          : `Listo: se generaron ${creadas} cuotas.`,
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
}
