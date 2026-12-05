import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { traducirError } from '../ficha/ficha.modelos';
import { incrustable } from './enlace-de-video';
import { VideoEjercicio } from './video-ejercicio';
import {
  DatosEjercicio,
  EQUIPOS,
  Ejercicio,
  EjerciciosService,
  GRUPOS,
  Musculo,
} from './ejercicios.service';

/** Formulario vacío para un ejercicio nuevo. */
function vacio(): DatosEjercicio {
  return {
    nombre: '',
    descripcion: null,
    equipo: 'MANCUERNAS',
    medida: 'REPETICIONES',
    principales: [],
    secundarios: [],
    videoUrl: null,
  };
}

/**
 * /ejercicios: el catálogo del gimnasio (ADR-0012). Buscar, filtrar por grupo muscular, crear y editar los propios y
 * ocultar los que no se usan. Los de fábrica no se editan.
 */
@Component({
  selector: 'app-pagina-ejercicios',
  imports: [RouterLink, VideoEjercicio],
  styles: `
    .filtros {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      align-items: end;
    }
    .filtros label {
      flex: 1 1 12rem;
    }
    .fila {
      padding: 0.75rem 0;
      border-bottom: 1px solid #e6e8ec;
    }
    .fila.oculto {
      opacity: 0.55;
    }
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem;
      margin: 0.25rem 0;
    }
    .chip {
      font-size: 0.8rem;
      border-radius: 999px;
      padding: 0.05rem 0.5rem;
      background: #eef2ff;
    }
    .chip.secundario {
      background: #f3f4f6;
    }
    .etiqueta {
      font-size: 0.75rem;
      color: #6b7280;
      margin-left: 0.4rem;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
    }
    .grilla {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(11rem, 1fr));
      gap: 0.25rem 0.75rem;
    }
    .grilla label {
      display: flex;
      gap: 0.4rem;
      align-items: center;
      font-weight: normal;
    }
    fieldset {
      border: 1px solid #e6e8ec;
      border-radius: 8px;
    }
  `,
  template: `
    <p><a routerLink="/ingresar">← Volver al inicio</a></p>

    @if (editando(); as e) {
      <form class="tarjeta" (submit)="$event.preventDefault(); guardar()">
        <h2>{{ e.id === null ? 'Nuevo ejercicio' : 'Editar ejercicio' }}</h2>
        <label
          >Nombre
          <input
            name="nombre"
            [value]="e.datos.nombre"
            (input)="cambiar({ nombre: valor($event) })"
            maxlength="80"
        /></label>
        <label
          >Descripción (cómo se hace)
          <textarea
            name="descripcion"
            rows="2"
            maxlength="500"
            [value]="e.datos.descripcion ?? ''"
            (input)="cambiar({ descripcion: valor($event) || null })"
          ></textarea>
        </label>
        <label
          >Equipo
          <select name="equipo" (change)="cambiar({ equipo: valor($event) })">
            @for (eq of equipos; track eq[0]) {
              <option [value]="eq[0]" [selected]="eq[0] === e.datos.equipo">{{ eq[1] }}</option>
            }
          </select>
        </label>
        <label
          >Se mide en
          <select name="medida" (change)="cambiar({ medida: valor($event) })">
            <option value="REPETICIONES" [selected]="e.datos.medida === 'REPETICIONES'">
              Series y repeticiones (con kilos)
            </option>
            <option value="TIEMPO" [selected]="e.datos.medida === 'TIEMPO'">
              Tiempo (segundos o minutos)
            </option>
          </select>
        </label>
        @for (tipo of tiposDeMusculo; track tipo.campo) {
          <fieldset>
            <legend>{{ tipo.titulo }}</legend>
            <div class="grilla">
              @for (m of musculos(); track m.codigo) {
                <label>
                  <input
                    type="checkbox"
                    [attr.name]="tipo.campo + '-' + m.codigo"
                    [checked]="e.datos[tipo.campo].includes(m.codigo)"
                    (change)="alternar(tipo.campo, m.codigo)"
                  />
                  {{ m.nombre }}
                </label>
              }
            </div>
          </fieldset>
        }
        <label
          >Video (opcional: enlace de YouTube o Vimeo)
          <input
            name="videoUrl"
            type="url"
            placeholder="https://www.youtube.com/watch?v=…"
            [value]="e.datos.videoUrl ?? ''"
            (input)="cambiar({ videoUrl: valor($event) || null })"
        /></label>
        @if (e.datos.videoUrl && !esVideo(e.datos.videoUrl)) {
          <p class="error">Ese enlace no es un video de YouTube o Vimeo.</p>
        } @else if (e.datos.videoUrl) {
          <app-video-ejercicio [enlace]="e.datos.videoUrl" [titulo]="e.datos.nombre" />
        }
        @if (errores().length > 0) {
          <ul class="error" role="alert">
            @for (er of errores(); track er) {
              <li>{{ traducir(er) }}</li>
            }
          </ul>
        }
        <div class="acciones">
          <button type="submit" [disabled]="ocupado()">Guardar</button>
          <button type="button" class="secundaria" (click)="editando.set(null)">Cancelar</button>
        </div>
      </form>
    } @else {
      <section class="tarjeta">
        <h2>Ejercicios</h2>
        <div class="filtros">
          <label
            >Buscar
            <input
              name="buscar"
              placeholder="sentadilla, bíceps…"
              [value]="texto()"
              (input)="buscarCon(valor($event))"
          /></label>
          <label
            >Grupo
            <select name="grupo" (change)="grupo.set(valor($event)); cargar()">
              <option value="">Todos</option>
              @for (g of grupos; track g.codigo) {
                <option [value]="g.codigo">{{ g.nombre }}</option>
              }
            </select>
          </label>
          <label class="secundario"
            ><input
              type="checkbox"
              name="ocultos"
              [checked]="ocultos()"
              (change)="ocultos.set(!ocultos()); cargar()"
            />
            Ver ocultos</label
          >
          <button type="button" (click)="nuevo()">Nuevo ejercicio</button>
        </div>
        @if (aviso()) {
          <p role="status">{{ aviso() }}</p>
        }
        <p class="secundario">{{ ejercicios().length }} ejercicios</p>
        @for (ej of ejercicios(); track ej.id) {
          <div class="fila" [class.oculto]="!ej.activo">
            <strong>{{ ej.nombre }}</strong>
            <span class="etiqueta"
              >{{ ej.origen === 'FABRICA' ? 'De fábrica' : 'Propio' }} · {{ equipo(ej.equipo) }}
              @if (!ej.activo) {
                · oculto
              }
            </span>
            <div class="chips">
              @for (m of ej.principales; track m) {
                <span class="chip">{{ nombreMusculo(m) }}</span>
              }
              @for (m of ej.secundarios; track m) {
                <span class="chip secundario">{{ nombreMusculo(m) }}</span>
              }
            </div>
            <div class="acciones">
              @if (ej.origen === 'GIMNASIO') {
                <button type="button" class="secundaria" (click)="editar(ej)">Editar</button>
              }
              <button type="button" class="secundaria" (click)="alternarVisible(ej)">
                {{ ej.activo ? 'Ocultar' : 'Mostrar' }}
              </button>
            </div>
          </div>
        } @empty {
          <p class="secundario">No hay ejercicios con ese filtro.</p>
        }
      </section>
    }
  `,
})
export class PaginaEjercicios implements OnInit {
  private readonly servicio = inject(EjerciciosService);
  private readonly destruir = inject(DestroyRef);

  protected readonly traducir = traducirError;
  protected readonly grupos = GRUPOS;
  protected readonly equipos = Object.entries(EQUIPOS);
  protected readonly tiposDeMusculo = [
    { campo: 'principales' as const, titulo: 'Músculos principales' },
    { campo: 'secundarios' as const, titulo: 'Músculos secundarios' },
  ];

  protected readonly ejercicios = signal<Ejercicio[]>([]);
  protected readonly musculos = signal<Musculo[]>([]);
  protected readonly texto = signal('');
  protected readonly grupo = signal('');
  protected readonly ocultos = signal(false);
  protected readonly aviso = signal('');
  protected readonly errores = signal<string[]>([]);
  protected readonly ocupado = signal(false);
  protected readonly editando = signal<{ id: number | null; datos: DatosEjercicio } | null>(null);
  private readonly nombres = computed(
    () => new Map(this.musculos().map((m) => [m.codigo, m.nombre] as const)),
  );
  private espera: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    this.destruir.onDestroy(() => this.espera && clearTimeout(this.espera));
  }

  async ngOnInit(): Promise<void> {
    try {
      this.musculos.set(await this.servicio.musculos());
    } catch {
      this.aviso.set('No se pudieron cargar los músculos.');
    }
    await this.cargar();
  }

  protected esVideo(enlace: string): boolean {
    return incrustable(enlace) !== null;
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected nombreMusculo(codigo: string): string {
    return this.nombres().get(codigo) ?? codigo;
  }

  protected equipo(codigo: string): string {
    return EQUIPOS[codigo] ?? codigo;
  }

  /** Espera a que deje de escribir (250 ms) antes de preguntarle al servidor: no un pedido por cada tecla. */
  protected buscarCon(texto: string): void {
    this.texto.set(texto);
    if (this.espera) clearTimeout(this.espera);
    this.espera = setTimeout(() => void this.cargar(), 250);
  }

  async cargar(): Promise<void> {
    try {
      this.ejercicios.set(await this.servicio.buscar(this.texto(), this.grupo(), this.ocultos()));
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    }
  }

  protected nuevo(): void {
    this.errores.set([]);
    this.editando.set({ id: null, datos: vacio() });
  }

  protected editar(ej: Ejercicio): void {
    this.errores.set([]);
    this.editando.set({
      id: ej.id,
      datos: {
        nombre: ej.nombre,
        descripcion: ej.descripcion,
        equipo: ej.equipo,
        medida: ej.medida,
        principales: [...ej.principales],
        secundarios: [...ej.secundarios],
        videoUrl: ej.videoUrl,
      },
    });
  }

  protected cambiar(cambio: Partial<DatosEjercicio>): void {
    const e = this.editando();
    if (e) this.editando.set({ ...e, datos: { ...e.datos, ...cambio } });
  }

  /** Marcar un músculo en una lista lo saca de la otra: no puede ser principal y secundario a la vez. */
  protected alternar(campo: 'principales' | 'secundarios', codigo: string): void {
    const e = this.editando();
    if (!e) return;
    const otro = campo === 'principales' ? 'secundarios' : 'principales';
    const lista = e.datos[campo].includes(codigo)
      ? e.datos[campo].filter((m) => m !== codigo)
      : [...e.datos[campo], codigo];
    this.cambiar({ [campo]: lista, [otro]: e.datos[otro].filter((m) => m !== codigo) });
  }

  protected async guardar(): Promise<void> {
    const e = this.editando();
    if (!e || this.ocupado()) return;
    this.ocupado.set(true);
    this.errores.set([]);
    try {
      const r = await this.servicio.guardar(e.id, e.datos);
      if (r.tipo === 'ok') {
        this.aviso.set(`"${e.datos.nombre.trim()}" guardado.`);
        this.editando.set(null);
        await this.cargar();
      } else if (r.tipo === 'errores') {
        this.errores.set(r.errores);
      } else {
        this.errores.set([r.mensaje]);
      }
    } catch {
      this.errores.set(['No se pudo conectar con el servidor. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async alternarVisible(ej: Ejercicio): Promise<void> {
    try {
      await this.servicio.cambiarVisible(ej.id, !ej.activo);
      this.aviso.set(
        ej.activo
          ? `"${ej.nombre}" oculto: no aparece al armar rutinas.`
          : `"${ej.nombre}" visible.`,
      );
      await this.cargar();
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    }
  }
}
