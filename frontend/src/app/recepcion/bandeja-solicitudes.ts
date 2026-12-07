import { Component, OnInit, inject, output, signal } from '@angular/core';
import {
  InscripcionPublicaService,
  SolicitudPendiente,
} from '../inscripcion-publica/inscripcion-publica.service';

/**
 * La bandeja de la recepción (ADR-0010): quienes se inscribieron desde la web y confirmaron su correo. Aprobar
 * crea la inscripción y le manda la invitación para la ficha (como en el mostrador); rechazar le manda un correo
 * genérico y el motivo queda interno.
 */
@Component({
  selector: 'app-bandeja-solicitudes',
  styles: `
    .fila {
      padding: 0.75rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .fila:last-child {
      border-bottom: 0;
    }
    .acciones {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin-top: 0.5rem;
    }
    .menor {
      font-size: 0.8rem;
      background: color-mix(in srgb, var(--color-alerta) 14%, var(--superficie));
      border-radius: 4px;
      padding: 0 0.35rem;
    }
  `,
  template: `
    <section class="tarjeta">
      <h2>Solicitudes de la web</h2>
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
      @for (s of solicitudes(); track s.id) {
        <div class="fila">
          <strong>{{ s.apellido }}, {{ s.nombre }}</strong>
          @if (s.esMenor) {
            <span class="menor">Menor</span>
          }
          <div class="secundario">
            {{ s.email }} · {{ s.celular }} · nació el {{ fecha(s.fechaNacimiento) }}
          </div>
          @if (rechazando() === s.id) {
            <label
              >Motivo (queda interno: no se lo mandamos)
              <input #motivo maxlength="500" autocomplete="off"
            /></label>
            <div class="acciones">
              <button type="button" (click)="rechazar(s, motivo.value)" [disabled]="ocupado()">
                Sí, rechazar
              </button>
              <button type="button" class="secundaria" (click)="rechazando.set(null)">
                Cancelar
              </button>
            </div>
          } @else {
            <div class="acciones">
              <button type="button" (click)="aprobar(s)" [disabled]="ocupado()">Aprobar</button>
              <button type="button" class="secundaria" (click)="rechazando.set(s.id)">
                Rechazar
              </button>
            </div>
          }
        </div>
      } @empty {
        <p class="secundario">No hay solicitudes esperando.</p>
      }
    </section>
  `,
})
export class BandejaSolicitudes implements OnInit {
  private readonly servicio = inject(InscripcionPublicaService);

  /** Avisa que se aprobó una: la lista de fichas pendientes de la recepción tiene una más. */
  readonly aprobada = output<void>();
  protected readonly solicitudes = signal<SolicitudPendiente[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  protected readonly rechazando = signal<number | null>(null);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected fecha(iso: string): string {
    const [anio, mes, dia] = iso.split('-');
    return `${dia}/${mes}/${anio}`;
  }

  protected async aprobar(s: SolicitudPendiente): Promise<void> {
    await this.ejecutar(async () => {
      const r = await this.servicio.aprobar(s.id);
      if (r.tipo === 'ok') {
        this.aviso.set(
          `Aprobada: le mandamos a ${s.nombre} ${s.apellido} la invitación para completar su ficha.`,
        );
        this.aprobada.emit();
      } else if (r.tipo === 'conflicto') {
        this.aviso.set(r.mensaje);
      } else {
        this.aviso.set('Esa solicitud ya no está pendiente (alguien la resolvió recién).');
      }
    });
  }

  protected async rechazar(s: SolicitudPendiente, motivo: string): Promise<void> {
    await this.ejecutar(async () => {
      const ok = await this.servicio.rechazar(s.id, motivo);
      this.aviso.set(
        ok
          ? `Rechazada. A ${s.nombre} le llega un correo genérico.`
          : 'Esa solicitud ya no está pendiente (alguien la resolvió recién).',
      );
      this.rechazando.set(null);
    });
  }

  private async ejecutar(accion: () => Promise<void>): Promise<void> {
    this.ocupado.set(true);
    this.aviso.set('');
    try {
      await accion();
      await this.cargar();
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      this.solicitudes.set(await this.servicio.solicitudes());
    } catch {
      this.aviso.set('No se pudieron cargar las solicitudes.');
    }
  }
}
