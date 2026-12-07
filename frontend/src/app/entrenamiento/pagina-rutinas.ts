import { Component, DestroyRef, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AlumnoBuscado, ResumenRutina, RutinasService } from './rutinas.service';

/**
 * /rutinas: el profesor busca a un alumno, ve sus rutinas y crea una nueva (ADR-0012). La rutina se arma en
 * /rutinas/:id.
 */
@Component({
  selector: 'app-pagina-rutinas',
  imports: [RouterLink],
  styles: `
    .fila {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
      padding: 0.6rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .resultado {
      text-align: left;
      width: 100%;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>

    <section class="tarjeta">
      <h2>Rutinas</h2>
      @if (alumno(); as a) {
        <p>
          <strong>{{ a.apellido }}, {{ a.nombre }}</strong>
          <button type="button" class="secundaria" (click)="cambiarAlumno()">
            Cambiar de alumno
          </button>
        </p>
        @for (r of rutinas(); track r.id) {
          <div class="fila">
            <div>
              <a [routerLink]="['/rutinas', r.id]">{{ r.nombre }}</a>
              <div class="secundario">
                @if (r.estado === 'ARCHIVADA') {
                  Archivada
                } @else if (r.versionPublicada) {
                  Publicada (versión {{ r.versionPublicada }})
                } @else {
                  Sin publicar
                }
                @if (r.borradorPendiente) {
                  · con cambios sin publicar
                }
              </div>
            </div>
          </div>
        } @empty {
          <p class="secundario">Todavía no tiene rutinas.</p>
        }
        <form (submit)="$event.preventDefault(); crear()">
          <h3>Nueva rutina</h3>
          <label
            >Nombre
            <input
              name="nombre"
              placeholder="Fuerza 3 días"
              maxlength="80"
              [value]="nombre()"
              (input)="nombre.set(valor($event))"
          /></label>
          <label
            >Objetivo (opcional)
            <input
              name="objetivo"
              maxlength="200"
              [value]="objetivo()"
              (input)="objetivo.set(valor($event))"
          /></label>
          <button type="submit" [disabled]="!nombre().trim() || ocupado()">Crear y armar</button>
        </form>
      } @else {
        <label
          >Buscar alumno
          <input
            name="buscar"
            placeholder="nombre, apellido o correo"
            (input)="buscar(valor($event))"
        /></label>
        @for (a of encontrados(); track a.id) {
          <button type="button" class="secundaria resultado" (click)="elegir(a)">
            {{ a.apellido }}, {{ a.nombre }}
            @if (a.email) {
              <span class="secundario">· {{ a.email }}</span>
            }
          </button>
        }
      }
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
    </section>
  `,
})
export class PaginaRutinas {
  private readonly servicio = inject(RutinasService);
  private readonly router = inject(Router);

  protected readonly encontrados = signal<AlumnoBuscado[]>([]);
  protected readonly alumno = signal<AlumnoBuscado | null>(null);
  protected readonly rutinas = signal<ResumenRutina[]>([]);
  protected readonly nombre = signal('');
  protected readonly objetivo = signal('');
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  private espera: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.espera && clearTimeout(this.espera));
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected buscar(texto: string): void {
    if (this.espera) clearTimeout(this.espera);
    this.espera = setTimeout(async () => {
      try {
        this.encontrados.set(texto.trim() ? await this.servicio.buscarAlumnos(texto) : []);
      } catch {
        this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
      }
    }, 250);
  }

  protected async elegir(a: AlumnoBuscado): Promise<void> {
    this.alumno.set(a);
    this.aviso.set('');
    try {
      this.rutinas.set(await this.servicio.deAlumno(a.id));
    } catch {
      this.aviso.set('No se pudieron cargar sus rutinas.');
    }
  }

  protected cambiarAlumno(): void {
    this.alumno.set(null);
    this.rutinas.set([]);
  }

  protected async crear(): Promise<void> {
    const a = this.alumno();
    if (!a || !this.nombre().trim() || this.ocupado()) return;
    this.ocupado.set(true);
    try {
      const id = await this.servicio.crear(a.id, this.nombre().trim(), this.objetivo());
      await this.router.navigate(['/rutinas', id]);
    } catch {
      this.aviso.set('No se pudo crear la rutina. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }
}
