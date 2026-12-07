import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  EjercicioHecho,
  MiEntrenamientoService,
  PuntoDeProgreso,
} from './mi-entrenamiento.service';

/** Qué se grafica: el peso si lo hay; si no, lo mejor en repeticiones o en tiempo. */
type Medida = 'peso' | 'repeticiones' | 'segundos';

const ANCHO = 600;
const ALTO = 220;
const MARGEN = { izq: 44, der: 16, arr: 16, aba: 28 };

/**
 * /progreso: el alumno elige un ejercicio y ve cómo le fue día a día (ADR-0012 §4).
 *
 * El gráfico es SVG a mano (una sola serie, sin librería): pesa nada y no hace falta más. Cada punto tiene su
 * tooltip y, debajo, la misma información en tabla (accesible para lectores de pantalla).
 */
@Component({
  selector: 'app-pagina-progreso',
  imports: [RouterLink],
  styles: `
    svg {
      width: 100%;
      height: auto;
      display: block;
    }
    .eje {
      stroke: var(--borde);
    }
    .etiqueta {
      fill: var(--texto-suave);
      font-size: 12px;
    }
    .linea {
      fill: none;
      stroke: var(--color-principal);
      stroke-width: 2;
    }
    .punto {
      fill: var(--color-principal);
      stroke: var(--superficie);
      stroke-width: 2;
    }
    .zona {
      fill: transparent;
    }
    .zona:hover + .punto,
    .zona:focus + .punto {
      r: 6;
    }
    table {
      width: 100%;
      border-collapse: collapse;
    }
    td,
    th {
      text-align: left;
      padding: 0.3rem;
      border-bottom: 1px solid var(--borde);
    }
  `,
  template: `
    <p><a routerLink="/entrenar" class="volver">Mi rutina</a></p>
    <section class="tarjeta">
      <h2>Mi progreso</h2>
      @if (ejercicios().length) {
        <label
          >Ejercicio
          <select name="ejercicio" (change)="elegir(numero($event))">
            @for (e of ejercicios(); track e.ejercicioId) {
              <option [value]="e.ejercicioId" [selected]="e.ejercicioId === elegido()?.ejercicioId">
                {{ e.nombre }} ({{ e.dias }} {{ e.dias === 1 ? 'día' : 'días' }})
              </option>
            }
          </select>
        </label>

        @if (grafico(); as g) {
          <h3>{{ g.titulo }}</h3>
          <svg [attr.viewBox]="'0 0 ' + ancho + ' ' + alto" role="img" [attr.aria-label]="g.titulo">
            @for (t of g.marcas; track t.valor) {
              <line
                class="eje"
                [attr.x1]="izq"
                [attr.x2]="ancho - der"
                [attr.y1]="t.y"
                [attr.y2]="t.y"
              />
              <text class="etiqueta" [attr.x]="izq - 6" [attr.y]="t.y + 4" text-anchor="end">
                {{ t.valor }}
              </text>
            }
            @if (g.puntos.length > 1) {
              <polyline class="linea" [attr.points]="g.linea" />
            }
            @for (p of g.puntos; track p.fecha) {
              <circle class="zona" [attr.cx]="p.x" [attr.cy]="p.y" r="14" tabindex="0">
                <title>{{ p.fecha }}: {{ p.texto }}</title>
              </circle>
              <circle class="punto" [attr.cx]="p.x" [attr.cy]="p.y" r="4" />
            }
            @for (p of g.extremos; track p.fecha) {
              <text class="etiqueta" [attr.x]="p.x" [attr.y]="alto - 8" text-anchor="middle">
                {{ p.fecha }}
              </text>
            }
          </svg>

          <table>
            <caption class="secundario">
              Día por día
            </caption>
            <thead>
              <tr>
                <th>Fecha</th>
                <th>Mejor</th>
                <th>Volumen (kg × reps)</th>
                <th>Series</th>
              </tr>
            </thead>
            <tbody>
              @for (p of puntos(); track p.fecha) {
                <tr>
                  <td>{{ fecha(p.fecha) }}</td>
                  <td>{{ mejor(p) }}</td>
                  <td>{{ p.volumen ? p.volumen : '—' }}</td>
                  <td>{{ p.series }}</td>
                </tr>
              }
            </tbody>
          </table>
        }
      } @else if (cargado()) {
        <p>Todavía no anotaste series. Entrená un día de tu rutina y acá vas a ver tu progreso.</p>
      }
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
    </section>
  `,
})
export class PaginaProgreso implements OnInit {
  private readonly servicio = inject(MiEntrenamientoService);

  protected readonly ancho = ANCHO;
  protected readonly alto = ALTO;
  protected readonly izq = MARGEN.izq;
  protected readonly der = MARGEN.der;

  protected readonly ejercicios = signal<EjercicioHecho[]>([]);
  protected readonly elegido = signal<EjercicioHecho | null>(null);
  protected readonly puntos = signal<PuntoDeProgreso[]>([]);
  protected readonly cargado = signal(false);
  protected readonly aviso = signal('');

  /** Qué medir: peso si alguna vez anotó kilos; si no, repeticiones o segundos según el ejercicio. */
  private readonly medida = computed<Medida>(() => {
    if (this.puntos().some((p) => p.pesoMaximo !== null && p.pesoMaximo > 0)) return 'peso';
    return this.elegido()?.medida === 'TIEMPO' ? 'segundos' : 'repeticiones';
  });

  protected readonly grafico = computed(() => {
    const puntos = this.puntos();
    if (!puntos.length) return null;
    const medida = this.medida();
    const valores = puntos.map((p) => this.valor(p, medida));
    const maximo = Math.max(...valores, 1);
    const tope = Math.ceil((maximo * 1.1) / 5) * 5;
    const altoUtil = ALTO - MARGEN.arr - MARGEN.aba;
    const anchoUtil = ANCHO - MARGEN.izq - MARGEN.der;
    const y = (v: number) => MARGEN.arr + altoUtil - (v / tope) * altoUtil;
    const x = (i: number) =>
      MARGEN.izq + (puntos.length === 1 ? anchoUtil / 2 : (i / (puntos.length - 1)) * anchoUtil);
    const dibujados = puntos.map((p, i) => ({
      fecha: this.fecha(p.fecha),
      x: x(i),
      y: y(valores[i]),
      texto: this.mejor(p),
    }));
    const unidad = medida === 'peso' ? 'kg' : medida === 'segundos' ? 's' : 'reps';
    return {
      titulo: `${this.elegido()?.nombre ?? ''}: ${medida === 'peso' ? 'peso máximo' : 'lo mejor'} por día (${unidad})`,
      puntos: dibujados,
      linea: dibujados.map((p) => `${p.x},${p.y}`).join(' '),
      // Fechas solo en la primera y la última: con muchas no entran.
      extremos: dibujados.length > 1 ? [dibujados[0], dibujados[dibujados.length - 1]] : dibujados,
      marcas: [0, tope / 2, tope].map((v) => ({ valor: v, y: y(v) })),
    };
  });

  async ngOnInit(): Promise<void> {
    try {
      const ejercicios = await this.servicio.ejercicios();
      this.ejercicios.set(ejercicios);
      if (ejercicios.length) await this.elegir(ejercicios[0].ejercicioId);
    } catch {
      this.aviso.set('No se pudo cargar tu progreso. Probá de nuevo.');
    } finally {
      this.cargado.set(true);
    }
  }

  protected numero(evento: Event): number {
    return Number((evento.target as HTMLSelectElement).value);
  }

  protected async elegir(ejercicioId: number): Promise<void> {
    this.elegido.set(this.ejercicios().find((e) => e.ejercicioId === ejercicioId) ?? null);
    try {
      this.puntos.set(await this.servicio.progreso(ejercicioId));
    } catch {
      this.aviso.set('No se pudo cargar ese ejercicio.');
    }
  }

  protected fecha(iso: string): string {
    const [anio, mes, dia] = iso.split('-');
    return `${dia}/${mes}/${anio.slice(2)}`;
  }

  protected mejor(p: PuntoDeProgreso): string {
    const cantidad =
      p.segundosMaximos !== null ? `${p.segundosMaximos} s` : `${p.repeticionesMaximas ?? 0} reps`;
    return p.pesoMaximo ? `${p.pesoMaximo} kg · ${cantidad}` : cantidad;
  }

  private valor(p: PuntoDeProgreso, medida: Medida): number {
    if (medida === 'peso') return Number(p.pesoMaximo ?? 0);
    if (medida === 'segundos') return p.segundosMaximos ?? 0;
    return p.repeticionesMaximas ?? 0;
  }
}
