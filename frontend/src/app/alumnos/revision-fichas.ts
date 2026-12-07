import { Component, OnInit, inject, output, signal } from '@angular/core';
import { FichaAlumno, OBJETIVOS } from '../ficha/ficha.modelos';
import { InscripcionesService, ResumenInscripcion } from '../recepcion/inscripciones.service';
import { AlumnosService, Resultado } from './alumnos.service';

/**
 * Revisión final de fichas (modo COMPLETO: INS-02/03, UC-06, ADR-0014). Aparece en /recepcion solo si hay fichas
 * esperando. Aprobar activa al alumno; pedir corrección le manda el motivo y un enlace nuevo; rechazar le manda un
 * correo genérico (el motivo queda interno).
 */
@Component({
  selector: 'app-revision-fichas',
  styles: `
    .item {
      border-top: 1px solid var(--borde);
      padding: 0.75rem 0;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      align-items: end;
    }
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.2rem 0.75rem;
    }
    dt {
      color: var(--texto-suave);
    }
  `,
  template: `
    @if (fichas().length) {
      <section class="tarjeta">
        <h2>Fichas para revisar</h2>
        @for (f of fichas(); track f.id) {
          <div class="item">
            <strong>{{ f.apellido }}, {{ f.nombre }}</strong>
            <span class="secundario"> · {{ f.email ?? 'sin correo' }}</span>
            @if (abierta()?.inscripcionId === f.id) {
              @if (abierta(); as d) {
                <dl>
                  <dt>Nacimiento</dt>
                  <dd>{{ d.fechaNacimiento }}{{ d.esMenor ? ' (menor)' : '' }}</dd>
                  <dt>DNI</dt>
                  <dd>{{ d.datos.dni }}</dd>
                  <dt>Dirección</dt>
                  <dd>{{ d.datos.direccion }}</dd>
                  <dt>Emergencia</dt>
                  <dd>{{ d.datos.emergenciaNombre }} · {{ d.datos.emergenciaTelefono }}</dd>
                  <dt>Objetivo</dt>
                  <dd>{{ objetivo(d.datos.objetivo) }}</dd>
                  @if (d.esMenor) {
                    <dt>Responsable</dt>
                    <dd>
                      {{ d.datos.responsableNombre }} ({{ d.datos.responsableVinculo }}) · DNI
                      {{ d.datos.responsableDni }} · {{ d.datos.responsableTelefono }}
                    </dd>
                  }
                </dl>
              }
              <div class="acciones">
                <button type="button" [disabled]="ocupado()" (click)="aprobar(f)">Aprobar</button>
                <label
                  >Motivo
                  <input
                    [attr.name]="'motivo' + f.id"
                    maxlength="500"
                    (input)="motivo.set(valor($event))"
                /></label>
                <button
                  type="button"
                  class="secundaria"
                  [disabled]="ocupado() || !motivo().trim()"
                  (click)="corregir(f)"
                >
                  Pedir corrección
                </button>
                <button
                  type="button"
                  class="secundaria"
                  [disabled]="ocupado()"
                  (click)="rechazar(f)"
                >
                  Rechazar
                </button>
              </div>
              <p class="secundario">
                Al pedir una corrección, el motivo le llega por correo. Al rechazar, no.
              </p>
            } @else {
              <button type="button" class="secundaria" (click)="abrir(f)">Revisar</button>
            }
          </div>
        }
      </section>
    }
    <!-- Afuera de la sección: el aviso se ve aunque fuera la última ficha que quedaba. -->
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
  `,
})
export class RevisionFichas implements OnInit {
  private readonly alumnos = inject(AlumnosService);
  private readonly inscripciones = inject(InscripcionesService);
  /** Para que la recepción recargue sus listas (una corrección vuelve a "fichas pendientes"). */
  readonly resuelta = output<void>();

  protected readonly fichas = signal<ResumenInscripcion[]>([]);
  protected readonly abierta = signal<FichaAlumno | null>(null);
  protected readonly motivo = signal('');
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected objetivo(valor: string | null): string {
    return OBJETIVOS.find((o) => o.valor === valor)?.texto ?? '—';
  }

  protected async abrir(f: ResumenInscripcion): Promise<void> {
    this.motivo.set('');
    try {
      this.abierta.set(await this.inscripciones.ficha(f.id));
    } catch {
      this.aviso.set('No se pudo abrir la ficha.');
    }
  }

  protected aprobar(f: ResumenInscripcion): Promise<void> {
    return this.hacer(() => this.alumnos.aprobarRevision(f.id), `${f.nombre} quedó activo/a.`);
  }

  protected corregir(f: ResumenInscripcion): Promise<void> {
    return this.hacer(
      () => this.alumnos.pedirCorreccion(f.id, this.motivo()),
      f.email
        ? `Le mandamos a ${f.email} qué corregir y un enlace nuevo.`
        : `Volvió a "Fichas pendientes": corregila en el mostrador.`,
    );
  }

  protected rechazar(f: ResumenInscripcion): Promise<void> {
    return this.hacer(
      () => this.alumnos.rechazarRevision(f.id, this.motivo()),
      'Inscripción rechazada.',
    );
  }

  private async hacer(accion: () => Promise<Resultado>, exito: string): Promise<void> {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.aviso.set('');
    try {
      const r = await accion();
      if (r.tipo === 'ok') this.aviso.set(exito);
      else if (r.tipo === 'errores') this.aviso.set(r.errores.join(' · '));
      else this.aviso.set('Ya no estaba en revisión (quizás otra persona la resolvió).');
      this.abierta.set(null);
      await this.cargar();
      this.resuelta.emit();
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      this.fichas.set(await this.alumnos.enRevision());
    } catch {
      this.aviso.set('No se pudieron cargar las fichas para revisar.');
    }
  }
}
