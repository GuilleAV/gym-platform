import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AlumnosService, ESTADOS_ALUMNO, EstadoAlumno, ListaAlumnos } from './alumnos.service';

/**
 * /alumnos: la lista de alumnos con buscador (ALU-01, ADR-0014). Busca por nombre, apellido, correo, DNI o
 * celular, sin importar acentos. Pagina de a 25: con 2.000 alumnos no se traen todos de una.
 */
@Component({
  selector: 'app-pagina-alumnos',
  imports: [RouterLink],
  styles: `
    .filtros {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
      align-items: end;
    }
    .fila {
      display: flex;
      justify-content: space-between;
      gap: 0.5rem;
      padding: 0.6rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .estado {
      font-size: 0.85rem;
      padding: 0.1rem 0.5rem;
      border-radius: 999px;
      background: var(--superficie-suave);
      white-space: nowrap;
      align-self: center;
    }
    .paginas {
      display: flex;
      gap: 0.5rem;
      align-items: center;
      margin-top: 0.75rem;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>
    <section class="tarjeta">
      <h2>Alumnos</h2>
      <div class="filtros">
        <label
          >Buscar
          <input
            name="buscar"
            type="search"
            placeholder="nombre, DNI, correo o celular"
            (input)="buscar(valor($event))"
        /></label>
        <label
          >Estado
          <select name="estado" (change)="filtrar(valor($event))">
            <option value="">Todos</option>
            @for (e of estados; track e.valor) {
              <option [value]="e.valor">{{ e.texto }}</option>
            }
          </select>
        </label>
      </div>

      @if (resultado(); as r) {
        <p class="secundario">{{ r.total }} {{ r.total === 1 ? 'alumno' : 'alumnos' }}</p>
        @for (a of r.alumnos; track a.id) {
          <div class="fila">
            <div>
              <a [routerLink]="['/alumnos', a.id]">{{ a.apellido }}, {{ a.nombre }}</a>
              <div class="secundario">
                {{ a.dni ? 'DNI ' + a.dni + ' · ' : '' }}{{ a.celular
                }}{{ a.email ? ' · ' + a.email : '' }}
              </div>
            </div>
            <span class="estado">{{ textoEstado(a.estado) }}</span>
          </div>
        } @empty {
          <p>No hay alumnos con ese criterio.</p>
        }
        @if (paginas() > 1) {
          <div class="paginas">
            <button
              type="button"
              class="secundaria"
              [disabled]="r.pagina === 0"
              (click)="irA(r.pagina - 1)"
            >
              ← Anterior
            </button>
            <span>Página {{ r.pagina + 1 }} de {{ paginas() }}</span>
            <button
              type="button"
              class="secundaria"
              [disabled]="r.pagina + 1 >= paginas()"
              (click)="irA(r.pagina + 1)"
            >
              Siguiente →
            </button>
          </div>
        }
      }
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
    </section>
  `,
})
export class PaginaAlumnos implements OnInit {
  private readonly servicio = inject(AlumnosService);

  protected readonly estados = ESTADOS_ALUMNO;
  protected readonly resultado = signal<ListaAlumnos | null>(null);
  protected readonly aviso = signal('');
  protected readonly paginas = computed(() => {
    const r = this.resultado();
    return r ? Math.ceil(r.total / r.porPagina) : 0;
  });
  private texto = '';
  private estado: EstadoAlumno | '' = '';
  private espera: ReturnType<typeof setTimeout> | null = null;
  /** Para descartar respuestas viejas: si se tipea rápido, la última búsqueda es la que vale. */
  private pedido = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.espera && clearTimeout(this.espera));
  }

  ngOnInit(): void {
    void this.cargar(0);
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected textoEstado(estado: EstadoAlumno): string {
    return {
      ACTIVO: 'Activo',
      FICHA_INCOMPLETA: 'Ficha incompleta',
      EN_REVISION: 'En revisión',
      INACTIVO: 'De baja',
    }[estado];
  }

  protected buscar(texto: string): void {
    this.texto = texto;
    if (this.espera) clearTimeout(this.espera);
    this.espera = setTimeout(() => void this.cargar(0), 300);
  }

  protected filtrar(estado: string): void {
    this.estado = estado as EstadoAlumno | '';
    void this.cargar(0);
  }

  protected irA(pagina: number): void {
    void this.cargar(pagina);
  }

  private async cargar(pagina: number): Promise<void> {
    const numero = ++this.pedido;
    try {
      const r = await this.servicio.listar(this.texto, this.estado, pagina);
      if (numero === this.pedido) this.resultado.set(r);
    } catch {
      this.aviso.set('No se pudo cargar la lista. Probá de nuevo.');
    }
  }
}
