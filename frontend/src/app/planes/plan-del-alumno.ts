import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import {
  EstadoMembresia,
  Membresia,
  Plan,
  PlanesService,
  ResultadoPlan,
  fechaCorta,
  hoyIso,
  pesos,
} from './planes.service';

/**
 * El plan de un alumno, dentro de su ficha (ADR-0018 paso 2). Lo usan la recepción y la administración.
 *
 * <p>Un solo formulario sirve para las dos cosas: si el alumno ya tiene un plan mensual y se elige otro mensual, el
 * botón pasa a "Cambiar de plan" (el actual termina el día anterior). Un paquete siempre se suma.</p>
 */
@Component({
  selector: 'app-plan-del-alumno',
  styles: `
    .membresia {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
      flex-wrap: wrap;
      padding: 0.6rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .etiqueta {
      display: inline-block;
      font-size: 0.8rem;
      padding: 0.1rem 0.5rem;
      border: 1px solid var(--borde);
      border-radius: 999px;
      margin-left: 0.4rem;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      align-items: end;
    }
  `,
  template: `
    <section class="tarjeta" aria-labelledby="titulo-plan">
      <h3 id="titulo-plan">Plan</h3>

      @for (m of actuales(); track m.id) {
        <div class="membresia">
          <div>
            <strong>{{ m.planNombre }}</strong>
            <span class="etiqueta">{{ textoEstado(m.estado) }}</span>
            <div class="secundario">{{ detalle(m) }}</div>
          </div>
          <button type="button" class="secundaria" [disabled]="ocupado()" (click)="terminar(m)">
            {{ textoTerminar(m) }}
          </button>
        </div>
      } @empty {
        <p class="secundario">No tiene ningún plan.</p>
      }

      @if (anteriores().length) {
        <details>
          <summary class="secundario">Planes anteriores ({{ anteriores().length }})</summary>
          @for (m of anteriores(); track m.id) {
            <div class="membresia">
              <div>
                {{ m.planNombre }} <span class="etiqueta">{{ textoEstado(m.estado) }}</span>
                <div class="secundario">{{ detalle(m) }}</div>
              </div>
            </div>
          }
        </details>
      }

      @if (activo()) {
        <form
          class="acciones"
          (submit)="$event.preventDefault(); asignar()"
          aria-label="Asignar plan"
          novalidate
        >
          <label
            >Plan
            <select name="plan" [value]="planElegido()" (change)="planElegido.set(valor($event))">
              <option value="">Elegí un plan…</option>
              @for (p of planes(); track p.id) {
                <option [value]="p.id" [disabled]="p.precioActual === null">
                  {{ p.nombre }} —
                  {{ p.precioActual === null ? 'todavía sin precio' : pesos(p.precioActual) }}
                </option>
              }
            </select></label
          >
          <label
            >Desde
            <input
              name="desdePlan"
              type="date"
              [min]="primeroDelMes"
              [value]="desde()"
              (input)="desde.set(valor($event))"
          /></label>
          <button type="submit" [disabled]="!planElegido() || ocupado()">
            {{ esCambio() ? 'Cambiar de plan' : 'Asignar' }}
          </button>
        </form>
        @if (esCambio()) {
          <p class="secundario">
            "{{ mensualActual()?.planNombre }}" termina el día anterior y el nuevo empieza ese día.
          </p>
        }
      } @else {
        <p class="secundario">Está dado de baja: reactivalo para asignarle un plan.</p>
      }

      @for (e of errores(); track e) {
        <p class="error" role="alert">{{ e }}</p>
      }
      @if (aviso()) {
        <p class="aviso" role="status">{{ aviso() }}</p>
      }
    </section>
  `,
})
export class PlanDelAlumno {
  private readonly servicio = inject(PlanesService);

  readonly alumnoId = input.required<number>();
  /** false si el alumno está dado de baja: no se le asigna nada. */
  readonly activo = input(true);
  /** Avisa que se asignó, cambió o terminó un plan (la cuenta corriente de la ficha se recarga). */
  readonly cambio = output<void>();

  protected readonly pesos = pesos;
  protected readonly hoy = hoyIso();
  protected readonly primeroDelMes = this.hoy.slice(0, 8) + '01';

  protected readonly membresias = signal<Membresia[]>([]);
  protected readonly planes = signal<Plan[]>([]);
  protected readonly planElegido = signal('');
  protected readonly desde = signal(this.hoy);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  /** La membresía que espera el segundo clic para terminarse. */
  private readonly confirmando = signal<number | null>(null);

  protected readonly actuales = computed(() =>
    this.membresias().filter((m) => m.estado === 'VIGENTE' || m.estado === 'PROGRAMADA'),
  );
  protected readonly anteriores = computed(() =>
    this.membresias().filter((m) => m.estado === 'VENCIDA' || m.estado === 'TERMINADA'),
  );
  /** El mensual sin fecha de fin (vigente o programado): el que un cambio de plan cerraría. */
  protected readonly mensualActual = computed(
    () => this.actuales().find((m) => m.tipo === 'MENSUAL' && m.hasta === null) ?? null,
  );
  protected readonly esCambio = computed(() => {
    const plan = this.planes().find((p) => String(p.id) === this.planElegido());
    return plan?.tipo === 'MENSUAL' && this.mensualActual() !== null;
  });

  constructor() {
    // Carga al recibir el alumno, y otra vez si cambia de estado (por ejemplo, al darlo de baja se cierra su plan).
    effect(() => {
      const id = this.alumnoId();
      this.activo();
      untracked(() => void this.cargar(id));
    });
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected textoEstado(estado: EstadoMembresia): string {
    return {
      PROGRAMADA: 'Programado',
      VIGENTE: 'Vigente',
      VENCIDA: 'Vencido',
      TERMINADA: 'Terminado',
    }[estado];
  }

  protected detalle(m: Membresia): string {
    const partes = [
      m.tipo === 'MENSUAL' ? 'Mensual' : `${m.clases} clases`,
      `desde ${fechaCorta(m.desde)}`,
    ];
    if (m.vence) partes.push(`vence ${fechaCorta(m.vence)}`);
    if (m.hasta) partes.push(`hasta ${fechaCorta(m.hasta)}`);
    if (m.motivoFin) partes.push(m.motivoFin);
    return partes.join(' · ');
  }

  protected textoTerminar(m: Membresia): string {
    if (this.confirmando() === m.id) return '¿Seguro? Tocá de nuevo';
    return m.estado === 'PROGRAMADA' ? 'Anular' : 'Terminar hoy';
  }

  protected asignar(): Promise<void> {
    return this.hacer(async () => {
      const planId = Number(this.planElegido());
      const desde = this.desde() || null;
      const nombre = this.planes().find((p) => p.id === planId)?.nombre ?? '';
      const cambio = this.esCambio();
      const r = cambio
        ? await this.servicio.cambiarPlan(this.alumnoId(), planId, desde)
        : await this.servicio.asignar(this.alumnoId(), planId, desde);
      if (this.fallo(r)) return;
      this.aviso.set(cambio ? `Listo: pasa a "${nombre}".` : `Listo: se asignó "${nombre}".`);
      this.planElegido.set('');
      this.desde.set(this.hoy);
    });
  }

  protected terminar(m: Membresia): Promise<void> {
    if (this.confirmando() !== m.id) {
      this.confirmando.set(m.id);
      return Promise.resolve();
    }
    this.confirmando.set(null);
    return this.hacer(async () => {
      const r = await this.servicio.terminar(this.alumnoId(), m.id, null);
      if (this.fallo(r)) return;
      this.aviso.set(
        m.estado === 'PROGRAMADA'
          ? `Se anuló "${m.planNombre}".`
          : `"${m.planNombre}" termina hoy.`,
      );
    });
  }

  /** true si no salió bien (y ya se mostró el motivo, sin el nombre técnico del campo adelante). */
  private fallo(r: ResultadoPlan): boolean {
    if (r.tipo === 'ok') return false;
    const mensajes =
      r.tipo === 'errores'
        ? r.errores
        : r.tipo === 'conflicto'
          ? [r.mensaje]
          : ['Ese alumno ya no existe. Volvé a la lista.'];
    this.errores.set(mensajes.map((e) => e.replace(/^(planId|desde|hasta|motivo):\s*/, '')));
    return true;
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    try {
      await accion();
      if (!this.errores().length) this.cambio.emit();
      await this.cargar(this.alumnoId());
    } catch {
      this.errores.set(['No se pudo conectar con el servidor. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(alumnoId: number): Promise<void> {
    const [membresias, planes] = await Promise.all([
      this.servicio.membresias(alumnoId),
      this.servicio.listar(false),
    ]);
    this.membresias.set(membresias);
    this.planes.set(planes);
  }
}
