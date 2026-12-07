import { Component, DestroyRef, OnInit, inject, input, output, signal } from '@angular/core';
import { EjercicioDelDia } from './rutinas.service';
import { VideoEjercicio } from './video-ejercicio';
import { FuenteDeEntrenamiento, SerieHecha, SesionEntrenamiento } from './mi-entrenamiento.service';

/** Cada cuánto se vuelve a pedir la sesión, por si se anotó algo en otro dispositivo (RUT-06). */
export const REFRESCO_MS = 5000;

/** Una fila en pantalla: lo indicado (si hay) y lo que anotó el alumno. */
interface Fila {
  numero: number;
  indicado: string;
  hecha: SerieHecha | null;
}

/** Lo que el alumno tipea antes de tocar ✓. */
interface Borrador {
  cantidad: number | null;
  peso: number | null;
}

/**
 * /entrenar/sesion/:id: el alumno entrena. Por cada ejercicio ve lo indicado y anota lo que hizo, serie por serie.
 *
 * - Los campos arrancan con lo indicado: si hizo exactamente eso, toca ✓ y listo.
 * - Cada ✓ se guarda en el momento (si se corta internet a mitad, lo anotado ya quedó).
 * - Manda el número de versión: si la sesión cambió en otro dispositivo, el servidor responde 409 y la pantalla
 *   recarga en vez de pisar lo que se anotó allá.
 * - Al guardar una serie arranca el descanso indicado.
 */
@Component({
  selector: 'app-sesion-entrenamiento',
  imports: [VideoEjercicio],
  styles: `
    .ejercicio {
      border-top: 1px solid var(--borde);
      padding: 0.75rem 0;
    }
    .serie {
      display: flex;
      align-items: end;
      gap: 0.5rem;
      flex-wrap: wrap;
      padding: 0.3rem 0;
    }
    .serie input {
      width: 5.5rem;
    }
    .hecha {
      color: var(--color-ok);
      font-weight: 600;
    }
    .descanso {
      position: sticky;
      bottom: 0;
      background: color-mix(in srgb, var(--color-alerta) 14%, var(--superficie));
      padding: 0.75rem;
      border-radius: 8px;
      text-align: center;
    }
  `,
  template: `
    @if (sesion(); as s) {
      <section class="tarjeta">
        <h2>{{ s.plan.nombre }}</h2>
        <p class="secundario">{{ s.rutina }} · versión {{ s.numeroVersion }}</p>
        @if (s.estado === 'TERMINADA') {
          <p><strong>Entrenamiento terminado.</strong> Igual podés corregir lo anotado.</p>
        }

        @for (ej of s.plan.ejercicios; track ej.id) {
          <div class="ejercicio">
            <h3>{{ ej.nombre }}</h3>
            @if (ej.nota) {
              <p>📝 {{ ej.nota }}</p>
            }
            <p class="secundario">
              @if (ej.descansoSeg) {
                Descanso {{ ej.descansoSeg }} s
              }
            </p>
            <app-video-ejercicio [enlace]="ej.videoUrl" [titulo]="ej.nombre" />
            @if (laVezPasada(ej); as anterior) {
              <p class="secundario">La vez pasada: {{ anterior }}</p>
            }
            @for (f of filas(ej); track f.numero) {
              <div class="serie">
                <span [class.hecha]="f.hecha">
                  {{ f.hecha ? '✓' : '' }} Serie {{ f.numero }}
                  @if (f.indicado) {
                    <span class="secundario">({{ f.indicado }})</span>
                  }
                </span>
                <label
                  >{{ ej.medida === 'TIEMPO' ? 'Segundos' : 'Reps' }}
                  <input
                    type="number"
                    inputmode="numeric"
                    min="0"
                    [attr.aria-label]="ej.nombre + ' serie ' + f.numero"
                    [value]="borrador(ej, f).cantidad ?? ''"
                    (input)="editar(ej, f, 'cantidad', $event)"
                /></label>
                <label
                  >Kg
                  <input
                    type="number"
                    inputmode="decimal"
                    min="0"
                    step="0.5"
                    [value]="borrador(ej, f).peso ?? ''"
                    (input)="editar(ej, f, 'peso', $event)"
                /></label>
                <button type="button" [disabled]="ocupado()" (click)="guardar(ej, f)">✓</button>
                @if (f.hecha) {
                  <button
                    type="button"
                    class="secundaria"
                    [disabled]="ocupado()"
                    (click)="borrar(ej, f)"
                  >
                    Borrar
                  </button>
                }
              </div>
            }
            @if (filas(ej).length < maxSeries) {
              <button type="button" class="secundaria" (click)="serieExtra(ej)">+ Serie</button>
            }
          </div>
        }

        @if (s.estado === 'EN_CURSO') {
          <button type="button" [disabled]="ocupado()" (click)="terminar()">
            Terminar entrenamiento
          </button>
        }
      </section>

      @if (descanso() > 0) {
        <div class="descanso" role="timer">
          Descanso: <strong>{{ descanso() }} s</strong>
          <button type="button" class="secundaria" (click)="parar()">Saltar</button>
        </div>
      }
    }
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
  `,
})
export class PantallaSesion implements OnInit {
  /** De dónde se lee y dónde se anota: el celular del alumno o la tablet del kiosco (ADR-0016). */
  readonly fuente = input.required<FuenteDeEntrenamiento>();
  readonly sesionId = input.required<number>();
  /** Se terminó el entrenamiento (la pantalla que lo contiene decide adónde ir). */
  readonly terminada = output<void>();

  protected readonly maxSeries = 20;
  protected readonly sesion = signal<SesionEntrenamiento | null>(null);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  protected readonly descanso = signal(0);
  /** Lo tipeado y no guardado, por "ejercicioDelDia-serie". */
  private readonly borradores = signal<Record<string, Borrador>>({});
  /** Series agregadas a mano (más de las indicadas), por ejercicio del día. */
  private readonly extras = signal<Record<number, number>>({});
  private reloj: ReturnType<typeof setInterval> | null = null;

  private refresco: ReturnType<typeof setInterval> | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.parar();
      if (this.refresco) clearInterval(this.refresco);
    });
  }

  async ngOnInit(): Promise<void> {
    await this.cargar();
    this.refresco = setInterval(() => void this.refrescar(), REFRESCO_MS);
  }

  /**
   * Sincronización (RUT-06): si la sesión cambió en otro dispositivo (otro número de versión), se trae la nueva. No
   * se refresca mientras se está guardando ni si hay algo tipeado sin guardar: no se le borra lo que está escribiendo.
   */
  private async refrescar(): Promise<void> {
    const actual = this.sesion();
    if (!actual || this.ocupado() || Object.keys(this.borradores()).length > 0) return;
    try {
      const nueva = await this.fuente().sesion(this.sesionId());
      if (nueva.version !== actual.version && !this.ocupado()) this.sesion.set(nueva);
    } catch {
      // Sin conexión un momento: se reintenta en el próximo ciclo.
    }
  }

  protected filas(ej: EjercicioDelDia): Fila[] {
    const hechas = (this.sesion()?.series ?? []).filter((s) => s.rutinaEjercicioId === ej.id);
    const cuantas = Math.max(
      ej.series.length,
      ...hechas.map((h) => h.numero),
      ej.series.length + (this.extras()[ej.id] ?? 0),
    );
    return Array.from({ length: cuantas }, (_, i) => {
      const plan = ej.series[i];
      return {
        numero: i + 1,
        indicado: plan ? this.texto(ej, plan.repeticiones, plan.segundos, plan.pesoSugerido) : '',
        hecha: hechas.find((h) => h.numero === i + 1) ?? null,
      };
    });
  }

  /** Lo que muestra cada campo: lo tipeado, si no lo anotado, si no lo indicado. */
  protected borrador(ej: EjercicioDelDia, f: Fila): Borrador {
    const tipeado = this.borradores()[this.clave(ej, f)];
    if (tipeado) return tipeado;
    if (f.hecha) {
      return {
        cantidad: ej.medida === 'TIEMPO' ? f.hecha.segundos : f.hecha.repeticiones,
        peso: f.hecha.peso,
      };
    }
    const plan = ej.series[f.numero - 1] ?? ej.series[ej.series.length - 1];
    return {
      cantidad: plan ? (ej.medida === 'TIEMPO' ? plan.segundos : plan.repeticiones) : null,
      peso: plan?.pesoSugerido ?? null,
    };
  }

  protected editar(ej: EjercicioDelDia, f: Fila, campo: keyof Borrador, evento: Event): void {
    const texto = (evento.target as HTMLInputElement).value;
    const actual = this.borrador(ej, f);
    this.borradores.update((b) => ({
      ...b,
      [this.clave(ej, f)]: { ...actual, [campo]: texto === '' ? null : Number(texto) },
    }));
  }

  protected serieExtra(ej: EjercicioDelDia): void {
    this.extras.update((e) => ({ ...e, [ej.id]: (e[ej.id] ?? 0) + 1 }));
  }

  protected laVezPasada(ej: EjercicioDelDia): string {
    const series = this.sesion()?.laVezPasada[String(ej.ejercicioId)] ?? [];
    return series.map((s) => this.texto(ej, s.repeticiones, s.segundos, s.peso)).join(', ');
  }

  protected async guardar(ej: EjercicioDelDia, f: Fila): Promise<void> {
    const b = this.borrador(ej, f);
    if (b.cantidad === null) {
      this.aviso.set(ej.medida === 'TIEMPO' ? 'Anotá los segundos.' : 'Anotá las repeticiones.');
      return;
    }
    const ok = await this.enviar(ej, f, {
      repeticiones: ej.medida === 'TIEMPO' ? null : b.cantidad,
      segundos: ej.medida === 'TIEMPO' ? b.cantidad : null,
      peso: b.peso,
    });
    if (ok && ej.descansoSeg) this.arrancarDescanso(ej.descansoSeg);
  }

  protected async borrar(ej: EjercicioDelDia, f: Fila): Promise<void> {
    await this.enviar(ej, f, { repeticiones: null, segundos: null, peso: null });
  }

  protected async terminar(): Promise<void> {
    const s = this.sesion();
    if (!s) return;
    this.ocupado.set(true);
    try {
      const r = await this.fuente().terminar(s.id, s.version);
      if (r.tipo === 'conflicto') {
        await this.recargarPorConflicto();
        return;
      }
      this.parar();
      this.terminada.emit();
    } catch {
      this.aviso.set('No se pudo terminar. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  protected parar(): void {
    if (this.reloj) clearInterval(this.reloj);
    this.reloj = null;
    this.descanso.set(0);
  }

  private async enviar(
    ej: EjercicioDelDia,
    f: Fila,
    valores: { repeticiones: number | null; segundos: number | null; peso: number | null },
  ): Promise<boolean> {
    const s = this.sesion();
    if (!s || this.ocupado()) return false;
    this.ocupado.set(true);
    this.aviso.set('');
    try {
      const r = await this.fuente().registrar(
        s.id,
        { rutinaEjercicioId: ej.id, numero: f.numero, ...valores },
        s.version,
      );
      if (r.tipo === 'conflicto') {
        await this.recargarPorConflicto();
        return false;
      }
      if (r.tipo === 'errores') {
        this.aviso.set(r.errores.join(' · '));
        return false;
      }
      // Actualiza en memoria: no hace falta volver a pedir toda la sesión.
      const otras = s.series.filter(
        (h) => !(h.rutinaEjercicioId === ej.id && h.numero === f.numero),
      );
      const borra = valores.repeticiones === null && valores.segundos === null;
      this.sesion.set({
        ...s,
        version: r.version,
        series: borra
          ? otras
          : [...otras, { rutinaEjercicioId: ej.id, numero: f.numero, ...valores }],
      });
      this.borradores.update((b) => {
        const copia = { ...b };
        delete copia[this.clave(ej, f)];
        return copia;
      });
      return true;
    } catch {
      this.aviso.set('No se pudo guardar. Revisá la conexión y tocá ✓ de nuevo.');
      return false;
    } finally {
      this.ocupado.set(false);
    }
  }

  private async recargarPorConflicto(): Promise<void> {
    await this.cargar();
    this.aviso.set(
      'Se anotó algo desde otro dispositivo: actualizamos la pantalla. Revisá y volvé a tocar ✓.',
    );
  }

  private async cargar(): Promise<void> {
    try {
      this.sesion.set(await this.fuente().sesion(this.sesionId()));
    } catch {
      this.aviso.set('No se encontró el entrenamiento.');
    }
  }

  private arrancarDescanso(segundos: number): void {
    this.parar();
    this.descanso.set(segundos);
    this.reloj = setInterval(() => {
      const quedan = this.descanso() - 1;
      if (quedan <= 0) this.parar();
      else this.descanso.set(quedan);
    }, 1000);
  }

  private clave(ej: EjercicioDelDia, f: Fila): string {
    return `${ej.id}-${f.numero}`;
  }

  private texto(
    ej: EjercicioDelDia,
    repeticiones: number | null,
    segundos: number | null,
    peso: number | null,
  ): string {
    const cantidad = ej.medida === 'TIEMPO' ? `${segundos ?? '?'} s` : `${repeticiones ?? '?'}`;
    return peso ? `${cantidad} × ${peso} kg` : cantidad;
  }
}
