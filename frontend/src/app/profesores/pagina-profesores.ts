import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { EditorFichaProfesor } from './editor-ficha';
import { DatosProfesor, FichaProfesor, Postulacion, ProfesoresService } from './profesores.service';

/**
 * /profesores (solo administrador, ADR-0013): las postulaciones que llegaron por la web y las fichas de los
 * profesores. Aprobar una postulación invita a la persona al personal con el rol Profesor.
 */
@Component({
  selector: 'app-pagina-profesores',
  imports: [RouterLink, EditorFichaProfesor],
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
    .texto-largo {
      white-space: pre-line;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>

    <section class="tarjeta">
      <h2>Postulaciones</h2>
      @for (p of postulaciones(); track p.id) {
        <div class="item">
          <strong>{{ p.apellido }}, {{ p.nombre }}</strong>
          <div class="secundario">{{ p.email }} · {{ p.celular }}</div>
          <p><strong>Especialidades:</strong> {{ p.especialidades }}</p>
          <p class="texto-largo"><strong>Formación:</strong> {{ p.formacion }}</p>
          @if (p.presentacion) {
            <p class="texto-largo">{{ p.presentacion }}</p>
          }
          <div class="acciones">
            <button type="button" [disabled]="ocupado()" (click)="aprobar(p)">
              Aprobar e invitar
            </button>
            <label
              >Motivo del rechazo (interno, opcional)
              <input
                [attr.name]="'motivo' + p.id"
                maxlength="500"
                (input)="motivos[p.id] = valor($event)"
            /></label>
            <button type="button" class="secundaria" [disabled]="ocupado()" (click)="rechazar(p)">
              Rechazar
            </button>
          </div>
        </div>
      } @empty {
        <p class="secundario">No hay postulaciones pendientes.</p>
      }
    </section>

    <section class="tarjeta">
      <h2>Profesores</h2>
      @for (f of profesores(); track f.usuarioId) {
        <div class="item">
          <div class="acciones">
            <div>
              <strong>{{ f.nombre }}</strong>
              <div class="secundario">
                {{ f.email }}
                @if (f.estadoCuenta !== 'ACTIVO') {
                  · todavía no activó su cuenta
                }
                @if (f.especialidades) {
                  · {{ f.especialidades }}
                }
              </div>
            </div>
            <label>
              <input
                type="checkbox"
                [checked]="f.visibleEnWeb"
                [disabled]="ocupado()"
                (change)="cambiarVisible(f, $event)"
              />
              Mostrar en la página web
            </label>
            <button
              type="button"
              class="secundaria"
              (click)="editando.set(editando() === f.usuarioId ? null : f.usuarioId)"
            >
              {{
                editando() === f.usuarioId
                  ? 'Cerrar'
                  : f.tieneFicha
                    ? 'Editar ficha'
                    : 'Completar ficha'
              }}
            </button>
          </div>
          @if (editando() === f.usuarioId) {
            <app-editor-ficha-profesor
              [ficha]="f"
              [errores]="errores()"
              [ocupado]="ocupado()"
              (guardar)="guardar(f, $event)"
            />
          }
        </div>
      } @empty {
        <p class="secundario">
          Todavía no hay profesores. Llegan aprobando una postulación o invitándolos desde Personal.
        </p>
      }
    </section>
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
  `,
})
export class PaginaProfesores implements OnInit {
  private readonly servicio = inject(ProfesoresService);

  protected readonly postulaciones = signal<Postulacion[]>([]);
  protected readonly profesores = signal<FichaProfesor[]>([]);
  protected readonly editando = signal<number | null>(null);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  protected readonly motivos: Record<number, string> = {};

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected async aprobar(p: Postulacion): Promise<void> {
    await this.hacer(
      () => this.servicio.aprobar(p.id),
      `Listo: le mandamos a ${p.email} el correo para activar su cuenta.`,
    );
  }

  protected async rechazar(p: Postulacion): Promise<void> {
    await this.hacer(
      () => this.servicio.rechazar(p.id, this.motivos[p.id] ?? ''),
      'Postulación rechazada. Le llegó un correo genérico (el motivo no se le manda).',
    );
  }

  protected async cambiarVisible(f: FichaProfesor, evento: Event): Promise<void> {
    const visible = (evento.target as HTMLInputElement).checked;
    await this.hacer(
      () => this.servicio.cambiarVisible(f.usuarioId, visible),
      visible
        ? `${f.nombre} aparece en la página web.`
        : `${f.nombre} ya no aparece en la página web.`,
    );
  }

  protected async guardar(f: FichaProfesor, datos: DatosProfesor): Promise<void> {
    const ok = await this.hacer(() => this.servicio.guardar(f.usuarioId, datos), 'Ficha guardada.');
    if (ok) this.editando.set(null);
  }

  /** Ejecuta un cambio, muestra el resultado y recarga las listas. */
  private async hacer(
    accion: () => ReturnType<ProfesoresService['aprobar']>,
    exito: string,
  ): Promise<boolean> {
    if (this.ocupado()) return false;
    this.ocupado.set(true);
    this.errores.set([]);
    this.aviso.set('');
    try {
      const r = await accion();
      if (r.tipo === 'ok') {
        this.aviso.set(exito);
        await this.cargar();
        return true;
      }
      if (r.tipo === 'errores') this.errores.set(r.errores);
      else if (r.tipo === 'conflicto') this.aviso.set(r.mensaje);
      else {
        this.aviso.set('Ya no estaba pendiente (quizás otra persona la resolvió).');
        await this.cargar();
      }
      return false;
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
      return false;
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      const [postulaciones, profesores] = await Promise.all([
        this.servicio.postulaciones(),
        this.servicio.listar(),
      ]);
      this.postulaciones.set(postulaciones);
      this.profesores.set(profesores);
    } catch {
      this.aviso.set('No se pudieron cargar los datos.');
    }
  }
}
