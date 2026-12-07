import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { incrustable } from './enlace-de-video';
import { VideoEjercicio } from './video-ejercicio';
import { Ejercicio, EjerciciosService } from './ejercicios.service';
import {
  ContenidoRutina,
  DetalleRutina,
  ResultadoRutina,
  RutinasService,
  VersionRutina,
} from './rutinas.service';

/** Lo que se edita en pantalla. Es una copia del borrador (o de la publicada): nada cambia hasta guardar. */
interface SerieEdit {
  repeticiones: number | null;
  segundos: number | null;
  pesoSugerido: number | null;
}
interface EjercicioEdit {
  ejercicioId: number;
  nombre: string;
  medida: 'REPETICIONES' | 'TIEMPO';
  descansoSeg: number | null;
  nota: string;
  videoUrl: string;
  series: SerieEdit[];
}
interface DiaEdit {
  nombre: string;
  ejercicios: EjercicioEdit[];
}

const MAX_DIAS = 7;
const MAX_EJERCICIOS = 20;
const MAX_SERIES = 10;

/**
 * /rutinas/:id: el editor de una rutina (ADR-0012).
 *
 * Por qué un borrador: el alumno sigue viendo la versión publicada mientras el profesor arma los cambios. Al
 * publicar, la publicada pasa a "anterior" (queda en el historial, con lo que el alumno registró sobre ella) y el
 * borrador se vuelve la nueva versión. Así nunca se pisa lo que el alumno ya hizo.
 */
@Component({
  selector: 'app-pagina-rutina',
  imports: [RouterLink, VideoEjercicio],
  styles: `
    .dia {
      border: 1px solid var(--borde);
      border-radius: 8px;
      padding: 0.75rem;
      margin: 0.75rem 0;
    }
    .ejercicio {
      border-top: 1px dashed var(--borde);
      padding: 0.6rem 0;
    }
    .serie {
      display: flex;
      gap: 0.5rem;
      align-items: end;
      flex-wrap: wrap;
    }
    .serie input {
      width: 6rem;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
    }
    .errores {
      color: var(--color-error);
    }
  `,
  template: `
    <p><a routerLink="/rutinas" class="volver">Rutinas</a></p>

    @if (rutina(); as r) {
      <section class="tarjeta">
        <h2>{{ r.nombre }}</h2>
        <p class="secundario">
          Alumno: {{ r.alumno }}
          @if (r.objetivo) {
            · {{ r.objetivo }}
          }
        </p>
        <p>
          @if (r.estado === 'ARCHIVADA') {
            <strong>Archivada.</strong> El alumno ya no la ve.
          } @else if (r.publicada) {
            Publicada: versión {{ r.publicada.numero }}.
          } @else {
            Todavía no se publicó: el alumno no la ve.
          }
          @if (r.borrador) {
            <strong>Hay cambios sin publicar.</strong>
          }
        </p>

        @if (r.estado === 'ACTIVA') {
          <label
            >Vigente desde
            <input
              type="date"
              name="desde"
              [value]="desde()"
              (input)="desde.set(valor($event)); tocar()"
          /></label>
          <label
            >Hasta (opcional)
            <input
              type="date"
              name="hasta"
              [value]="hasta()"
              (input)="hasta.set(valor($event)); tocar()"
          /></label>

          @for (dia of dias(); track $index; let d = $index) {
            <div class="dia">
              <div class="acciones">
                <label
                  >Día {{ d + 1 }}
                  <input
                    [attr.name]="'dia' + d"
                    maxlength="40"
                    [value]="dia.nombre"
                    (input)="dia.nombre = valor($event); tocar()"
                /></label>
                <button type="button" class="secundaria" (click)="quitarDia(d)">Quitar día</button>
              </div>

              @for (ej of dia.ejercicios; track $index; let e = $index) {
                <div class="ejercicio">
                  <div class="acciones">
                    <strong>{{ e + 1 }}. {{ ej.nombre }}</strong>
                    <button
                      type="button"
                      class="secundaria"
                      [disabled]="e === 0"
                      (click)="mover(dia, e, -1)"
                    >
                      ↑
                    </button>
                    <button
                      type="button"
                      class="secundaria"
                      [disabled]="e === dia.ejercicios.length - 1"
                      (click)="mover(dia, e, 1)"
                    >
                      ↓
                    </button>
                    <button type="button" class="secundaria" (click)="quitarEjercicio(dia, e)">
                      Quitar
                    </button>
                  </div>
                  @for (s of ej.series; track $index; let k = $index) {
                    <div class="serie">
                      <span>Serie {{ k + 1 }}</span>
                      @if (ej.medida === 'TIEMPO') {
                        <label
                          >Segundos
                          <input
                            type="number"
                            min="1"
                            max="7200"
                            [value]="s.segundos ?? ''"
                            (input)="s.segundos = numero($event); tocar()"
                        /></label>
                      } @else {
                        <label
                          >Repeticiones
                          <input
                            type="number"
                            min="1"
                            max="100"
                            [value]="s.repeticiones ?? ''"
                            (input)="s.repeticiones = numero($event); tocar()"
                        /></label>
                      }
                      <label
                        >Peso (kg)
                        <input
                          type="number"
                          min="0"
                          step="0.5"
                          [value]="s.pesoSugerido ?? ''"
                          (input)="s.pesoSugerido = numero($event); tocar()"
                      /></label>
                      <button
                        type="button"
                        class="secundaria"
                        [disabled]="ej.series.length === 1"
                        (click)="quitarSerie(ej, k)"
                      >
                        Quitar serie
                      </button>
                    </div>
                  }
                  <div class="acciones">
                    <button
                      type="button"
                      class="secundaria"
                      [disabled]="ej.series.length >= maxSeries"
                      (click)="agregarSerie(ej)"
                    >
                      + Serie
                    </button>
                    <label
                      >Descanso (seg)
                      <input
                        type="number"
                        min="0"
                        max="900"
                        [value]="ej.descansoSeg ?? ''"
                        (input)="ej.descansoSeg = numero($event); tocar()"
                    /></label>
                  </div>
                  <label
                    >Nota para el alumno
                    <input
                      maxlength="300"
                      [value]="ej.nota"
                      (input)="ej.nota = valor($event); tocar()"
                  /></label>
                  <label
                    >Video propio (YouTube o Vimeo, opcional)
                    <input
                      type="url"
                      maxlength="300"
                      [value]="ej.videoUrl"
                      (input)="ej.videoUrl = valor($event); tocar()"
                  /></label>
                  @if (ej.videoUrl.trim() && !esVideo(ej.videoUrl)) {
                    <p class="errores">Ese enlace no es un video de YouTube o Vimeo.</p>
                  } @else if (ej.videoUrl.trim()) {
                    <app-video-ejercicio [enlace]="ej.videoUrl" [titulo]="ej.nombre" />
                  }
                </div>
              }

              @if (agregandoEn() === d) {
                <label
                  >Buscar ejercicio
                  <input name="buscarEjercicio" (input)="buscarEjercicio(valor($event))" />
                </label>
                @for (opcion of opciones(); track opcion.id) {
                  <button type="button" class="secundaria" (click)="agregarEjercicio(dia, opcion)">
                    {{ opcion.nombre }}
                  </button>
                }
                <button type="button" class="secundaria" (click)="agregandoEn.set(null)">
                  Cerrar
                </button>
              } @else if (dia.ejercicios.length < maxEjercicios) {
                <button type="button" (click)="abrirBuscador(d)">+ Ejercicio</button>
              }
            </div>
          }
          @if (dias().length < maxDias) {
            <button type="button" class="secundaria" (click)="agregarDia()">+ Día</button>
          }

          @if (errores().length) {
            <ul class="errores" role="alert">
              @for (e of errores(); track e) {
                <li>{{ e }}</li>
              }
            </ul>
          }
          <div class="acciones">
            <button
              type="button"
              class="secundaria"
              [disabled]="ocupado() || !sucio()"
              (click)="guardar()"
            >
              Guardar borrador
            </button>
            <button type="button" [disabled]="ocupado() || !sePuedePublicar()" (click)="publicar()">
              Publicar
            </button>
            @if (r.borrador) {
              <button type="button" class="secundaria" [disabled]="ocupado()" (click)="descartar()">
                Descartar cambios
              </button>
            }
          </div>
        }

        @if (aviso()) {
          <p role="status">{{ aviso() }}</p>
        }
      </section>

      <section class="tarjeta">
        <h3>Historial de versiones</h3>
        @for (v of r.versiones; track v.id) {
          <p>Versión {{ v.numero }} · publicada {{ fecha(v.publicadaEn) }}</p>
        } @empty {
          <p class="secundario">Sin versiones publicadas.</p>
        }
        @if (r.estado === 'ACTIVA') {
          <button
            type="button"
            class="secundaria"
            [disabled]="ocupado()"
            (click)="cambiarActiva(false)"
          >
            Archivar rutina
          </button>
        } @else {
          <button type="button" [disabled]="ocupado()" (click)="cambiarActiva(true)">
            Volver a activar
          </button>
        }
      </section>
    } @else if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
  `,
})
export class PaginaRutina implements OnInit {
  private readonly servicio = inject(RutinasService);
  private readonly ejercicios = inject(EjerciciosService);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  protected readonly maxDias = MAX_DIAS;
  protected readonly maxEjercicios = MAX_EJERCICIOS;
  protected readonly maxSeries = MAX_SERIES;

  protected readonly rutina = signal<DetalleRutina | null>(null);
  protected readonly dias = signal<DiaEdit[]>([]);
  protected readonly desde = signal('');
  protected readonly hasta = signal('');
  protected readonly sucio = signal(false);
  protected readonly ocupado = signal(false);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly agregandoEn = signal<number | null>(null);
  protected readonly opciones = signal<Ejercicio[]>([]);
  private espera: ReturnType<typeof setTimeout> | null = null;

  /** Se puede publicar si hay cambios (guardados o no) y al menos un ejercicio. */
  protected readonly sePuedePublicar = computed(
    () =>
      (this.sucio() || !!this.rutina()?.borrador) &&
      this.dias().some((d) => d.ejercicios.length > 0),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.espera && clearTimeout(this.espera));
  }

  ngOnInit(): void {
    void this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  /** Un campo numérico vacío es "sin dato" (null), no cero. */
  protected numero(evento: Event): number | null {
    const texto = (evento.target as HTMLInputElement).value;
    return texto === '' ? null : Number(texto);
  }

  protected esVideo(enlace: string): boolean {
    return incrustable(enlace) !== null;
  }

  protected fecha(iso: string): string {
    return new Date(iso).toLocaleDateString('es-AR');
  }

  /** Cada cambio en pantalla: marca que hay algo sin guardar y avisa a Angular (señal nueva). */
  protected tocar(): void {
    this.sucio.set(true);
    this.dias.update((d) => [...d]);
  }

  protected agregarDia(): void {
    this.dias.update((d) => [...d, { nombre: `Día ${d.length + 1}`, ejercicios: [] }]);
    this.sucio.set(true);
  }

  protected quitarDia(indice: number): void {
    this.dias.update((d) => d.filter((_, i) => i !== indice));
    this.agregandoEn.set(null);
    this.sucio.set(true);
  }

  protected abrirBuscador(indice: number): void {
    this.agregandoEn.set(indice);
    this.opciones.set([]);
  }

  protected buscarEjercicio(texto: string): void {
    if (this.espera) clearTimeout(this.espera);
    this.espera = setTimeout(async () => {
      try {
        this.opciones.set(
          texto.trim() ? (await this.ejercicios.buscar(texto, '', false)).slice(0, 10) : [],
        );
      } catch {
        this.aviso.set('No se pudo buscar. Probá de nuevo.');
      }
    }, 250);
  }

  protected agregarEjercicio(dia: DiaEdit, e: Ejercicio): void {
    // Arranca con 3 series vacías: es lo más común y ahorra clics.
    const serie = (): SerieEdit => ({ repeticiones: null, segundos: null, pesoSugerido: null });
    dia.ejercicios.push({
      ejercicioId: e.id,
      nombre: e.nombre,
      medida: e.medida,
      descansoSeg: 60,
      nota: '',
      videoUrl: '',
      series: [serie(), serie(), serie()],
    });
    this.agregandoEn.set(null);
    this.tocar();
  }

  protected quitarEjercicio(dia: DiaEdit, indice: number): void {
    dia.ejercicios.splice(indice, 1);
    this.tocar();
  }

  protected mover(dia: DiaEdit, indice: number, paso: -1 | 1): void {
    const [e] = dia.ejercicios.splice(indice, 1);
    dia.ejercicios.splice(indice + paso, 0, e);
    this.tocar();
  }

  protected agregarSerie(ej: EjercicioEdit): void {
    // Copia la última: lo normal es repetir y ajustar.
    const ultima = ej.series[ej.series.length - 1];
    ej.series.push({ ...ultima });
    this.tocar();
  }

  protected quitarSerie(ej: EjercicioEdit, indice: number): void {
    ej.series.splice(indice, 1);
    this.tocar();
  }

  protected async guardar(): Promise<boolean> {
    if (this.ocupado()) return false;
    this.ocupado.set(true);
    this.errores.set([]);
    try {
      const r = await this.servicio.guardarBorrador(this.rutina()!.id, this.contenido());
      if (!this.resultadoOk(r)) return false;
      this.sucio.set(false);
      this.aviso.set('Borrador guardado. El alumno sigue viendo la versión publicada.');
      await this.cargar();
      return true;
    } catch {
      this.aviso.set('No se pudo guardar. Probá de nuevo.');
      return false;
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async publicar(): Promise<void> {
    if (this.sucio() && !(await this.guardar())) return;
    this.ocupado.set(true);
    try {
      const r = await this.servicio.publicar(this.rutina()!.id);
      if (!this.resultadoOk(r)) return;
      this.aviso.set('Rutina publicada: el alumno ya la ve.');
      await this.cargar();
    } catch {
      this.aviso.set('No se pudo publicar. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async descartar(): Promise<void> {
    this.ocupado.set(true);
    try {
      await this.servicio.descartarBorrador(this.rutina()!.id);
      this.sucio.set(false);
      this.aviso.set('Se descartaron los cambios.');
      await this.cargar();
    } catch {
      this.aviso.set('No se pudo descartar. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async cambiarActiva(activa: boolean): Promise<void> {
    this.ocupado.set(true);
    try {
      await this.servicio.cambiarActiva(this.rutina()!.id, activa);
      await this.cargar();
    } catch {
      this.aviso.set('No se pudo cambiar el estado. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      const r = await this.servicio.ver(this.id);
      this.rutina.set(r);
      if (!this.sucio()) this.editarDesde(r.borrador ?? r.publicada);
    } catch {
      this.aviso.set('No se encontró la rutina.');
    }
  }

  /** Copia la versión a la estructura editable (el borrador si hay; si no, la publicada como punto de partida). */
  private editarDesde(v: VersionRutina | null): void {
    this.desde.set(v?.vigenteDesde ?? '');
    this.hasta.set(v?.vigenteHasta ?? '');
    this.dias.set(
      (v?.dias ?? []).map((d) => ({
        nombre: d.nombre,
        ejercicios: d.ejercicios.map((e) => ({
          ejercicioId: e.ejercicioId,
          nombre: e.nombre,
          medida: e.medida,
          descansoSeg: e.descansoSeg,
          nota: e.nota ?? '',
          videoUrl: e.videoPropio ?? '',
          series: e.series.map((s) => ({
            repeticiones: s.repeticiones,
            segundos: s.segundos,
            pesoSugerido: s.pesoSugerido,
          })),
        })),
      })),
    );
    if (!v) this.dias.set([{ nombre: 'Día 1', ejercicios: [] }]);
  }

  private contenido(): ContenidoRutina {
    return {
      vigenteDesde: this.desde() || null,
      vigenteHasta: this.hasta() || null,
      dias: this.dias().map((d) => ({
        nombre: d.nombre.trim(),
        ejercicios: d.ejercicios.map((e) => ({
          ejercicioId: e.ejercicioId,
          descansoSeg: e.descansoSeg,
          nota: e.nota.trim() || null,
          videoUrl: e.videoUrl.trim() || null,
          // Solo se manda la medida que corresponde al ejercicio.
          series: e.series.map((s) => ({
            repeticiones: e.medida === 'TIEMPO' ? null : s.repeticiones,
            segundos: e.medida === 'TIEMPO' ? s.segundos : null,
            pesoSugerido: s.pesoSugerido,
          })),
        })),
      })),
    };
  }

  private resultadoOk(r: ResultadoRutina): boolean {
    if (r.tipo === 'ok') return true;
    if (r.tipo === 'errores') this.errores.set(r.errores.map((e) => this.legible(e)));
    else this.aviso.set(r.mensaje);
    return false;
  }

  /**
   * El servidor dice dónde está cada error con una ruta ("dias[0].ejercicios[1].series[2].repeticiones: ...").
   * Acá se traduce a algo que entienda el profesor: "Día 1 · ejercicio 2 · serie 3 · repeticiones: ...".
   */
  private legible(error: string): string {
    return error
      .replace(/dias\[(\d+)]/g, (_, i) => `Día ${Number(i) + 1}`)
      .replace(/\.ejercicios\[(\d+)]/g, (_, i) => ` · ejercicio ${Number(i) + 1}`)
      .replace(/\.series\[(\d+)]/g, (_, i) => ` · serie ${Number(i) + 1}`)
      .replace(/\.(\w+):/, (_, campo) => ` · ${NOMBRES[campo] ?? campo}:`)
      .replace(/^vigenteHasta:/, 'Vigente hasta:')
      .replace(/^dias:/, 'Días:');
  }
}

const NOMBRES: Record<string, string> = {
  nombre: 'nombre',
  ejercicioId: 'ejercicio',
  descansoSeg: 'descanso',
  nota: 'nota',
  videoUrl: 'video',
  repeticiones: 'repeticiones',
  segundos: 'segundos',
  pesoSugerido: 'peso',
  series: 'series',
  ejercicios: 'ejercicios',
};
