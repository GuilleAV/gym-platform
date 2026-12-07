import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Foto, FotosService } from '../fotos/fotos.service';
import { Bloque, PaginaPublica, Tema } from '../pagina-publica/pagina.modelos';
import { Modo, avisosDeContraste, modoDe } from '../tema/colores';
import { TemaService } from '../tema/tema.service';
import { VistaPagina } from '../pagina-publica/vista-pagina';
import { SesionService } from '../sesion/sesion.service';
import { CATALOGO, erroresPorBloque, nombreDe } from './catalogo';
import { EditorBloque } from './editor-bloque';
import { SelectorFotos } from './selector-fotos';
import { EditorService, Version } from './editor.service';

/**
 * /pagina: el editor de la página pública para el diseñador y el superadmin (ADR-0009).
 *
 * Se trabaja sobre una copia en memoria: ordenar, prender, apagar, completar campos. "Guardar borrador" la manda al
 * servidor (el público no ve nada). "Publicar" guarda y publica. La vista previa usa EXACTAMENTE el mismo dibujo que
 * la página pública (VistaPagina): lo que se ve es lo que va a quedar.
 */
@Component({
  selector: 'app-pagina-editor',
  imports: [RouterLink, EditorBloque, VistaPagina, SelectorFotos],
  template: `
    <a routerLink="/ingresar" class="volver">Volver</a>

    <section class="tarjeta">
      <h2>Página pública</h2>
      <p class="secundario">
        @if (publicadaEn()) {
          Publicada por última vez: {{ publicadaEn() }}.
        } @else {
          Todavía no se publicó: el público ve una portada mínima.
        }
        @if (sinGuardar()) {
          <strong>Hay cambios sin guardar.</strong>
        } @else if (cambiosSinPublicar()) {
          <strong>Hay cambios guardados sin publicar.</strong>
        }
      </p>
      <div class="acciones">
        <button type="button" class="secundaria" (click)="vistaPrevia.set(!vistaPrevia())">
          {{ vistaPrevia() ? 'Volver a editar' : 'Vista previa' }}
        </button>
        <button
          type="button"
          class="secundaria"
          [disabled]="ocupado() || !sinGuardar()"
          (click)="guardar()"
        >
          Guardar borrador
        </button>
        <button type="button" [disabled]="ocupado()" (click)="publicar()">Publicar</button>
      </div>
      @for (e of erroresGenerales(); track e) {
        <p class="error" role="alert">{{ e }}</p>
      }
      @if (aviso()) {
        <p class="aviso" role="status">{{ aviso() }}</p>
      }
    </section>

    @if (vistaPrevia()) {
      <div class="vista-previa">
        <app-vista-pagina [pagina]="paginaPrevia()" />
      </div>
    } @else {
      @for (
        bloque of bloques();
        track $index;
        let i = $index;
        let primero = $first;
        let ultimo = $last
      ) {
        <section class="tarjeta bloque-editor" [class.apagado]="!bloque.visible">
          <header class="encabezado-bloque">
            <h3>{{ nombre(bloque.tipo) }}</h3>
            <label class="en-linea">
              <input type="checkbox" [checked]="bloque.visible" (change)="alternarVisible(i)" />
              Visible
            </label>
            <button
              type="button"
              class="secundaria"
              [disabled]="primero"
              (click)="mover(i, -1)"
              aria-label="Subir"
            >
              ↑
            </button>
            <button
              type="button"
              class="secundaria"
              [disabled]="ultimo"
              (click)="mover(i, 1)"
              aria-label="Bajar"
            >
              ↓
            </button>
            <button type="button" class="secundaria" (click)="quitar(i)">Quitar</button>
          </header>
          <app-editor-bloque [bloque]="bloque" [fotos]="fotos()" (cambio)="reemplazar(i, $event)" />
          @for (e of erroresDe(i); track e) {
            <p class="error" role="alert">{{ e }}</p>
          }
        </section>
      }

      @if (faltantes().length > 0) {
        <section class="tarjeta">
          <label>
            Agregar un bloque
            <select name="nuevo" (change)="agregar($event)">
              <option value="">Elegí uno…</option>
              @for (c of faltantes(); track c.tipo) {
                <option [value]="c.tipo">{{ c.nombre }}</option>
              }
            </select>
          </label>
        </section>
      }

      @if (esSuperadmin()) {
        <!-- Colores y logo: solo el superadmin (ADR-0009 §3). El diseñador no ve esta sección y el backend se lo niega. -->
        <section class="tarjeta">
          <h3>Colores y logo <span class="secundario">(solo superadmin)</span></h3>
          <div class="en-linea">
            <label class="en-linea">
              Principal
              <input
                type="color"
                name="colorPrincipal"
                [value]="tema().colorPrincipal"
                (input)="ponerColor('colorPrincipal', $event)"
              />
            </label>
            <label class="en-linea">
              Secundario
              <input
                type="color"
                name="colorSecundario"
                [value]="tema().colorSecundario"
                (input)="ponerColor('colorSecundario', $event)"
              />
            </label>
          </div>
          <fieldset class="en-linea" style="border: 0; padding: 0; margin: 0">
            <legend class="secundario" style="margin-bottom: 0.35rem">Fondo</legend>
            <label class="en-linea" style="font-weight: 500">
              <input
                type="radio"
                name="modo"
                value="CLARO"
                [checked]="modo() === 'CLARO'"
                (change)="ponerModo('CLARO')"
              />
              Claro
            </label>
            <label class="en-linea" style="font-weight: 500">
              <input
                type="radio"
                name="modo"
                value="OSCURO"
                [checked]="modo() === 'OSCURO'"
                (change)="ponerModo('OSCURO')"
              />
              Oscuro
            </label>
          </fieldset>
          @for (a of avisosTema(); track a) {
            <p class="aviso-contraste" role="status">{{ a }}</p>
          }
          <p class="secundario">Logo (de la galería; uno con fondo transparente queda mejor):</p>
          <app-selector-fotos
            [fotos]="fotos()"
            [elegidas]="tema().logo ? [tema().logo!] : []"
            (cambio)="ponerLogo($event[0] ?? null)"
          />
          <button type="button" [disabled]="ocupado()" (click)="guardarTema()">
            Guardar colores y logo
          </button>
          @for (e of erroresTema(); track e) {
            <p class="error" role="alert">{{ e }}</p>
          }
        </section>
      }

      <section class="tarjeta">
        <h3>Historial</h3>
        <button type="button" class="secundaria" (click)="cargarVersiones()">
          Ver versiones publicadas
        </button>
        @for (v of versiones(); track v.id) {
          <p>
            {{ v.publicadaEn }} {{ v.estado === 'PUBLICADA' ? '(la actual)' : '' }}
            @if (v.estado === 'ARCHIVADA') {
              <button type="button" class="secundaria" (click)="restaurar(v)">Restaurar</button>
            }
          </p>
        }
      </section>
    }
  `,
})
export class PaginaEditor implements OnInit {
  private readonly servicio = inject(EditorService);
  private readonly fotosServicio = inject(FotosService);
  private readonly sesion = inject(SesionService);
  private readonly temaDeLaApp = inject(TemaService);

  protected readonly bloques = signal<Bloque[]>([]);
  protected readonly fotos = signal<Foto[]>([]);
  protected readonly versiones = signal<Version[]>([]);
  protected readonly tema = signal<Tema>({
    logo: null,
    colorPrincipal: '#1D4ED8',
    colorSecundario: '#F59E0B',
    modo: 'CLARO',
  });
  protected readonly modo = computed(() => modoDe(this.tema()));
  /** Avisa (sin impedir) si el color principal casi no se ve sobre el fondo elegido (ADR-0017). */
  protected readonly avisosTema = computed(() => avisosDeContraste(this.tema()));
  protected readonly publicadaEn = signal('');
  protected readonly cambiosSinPublicar = signal(false);
  protected readonly sinGuardar = signal(false);
  protected readonly vistaPrevia = signal(false);
  protected readonly ocupado = signal(false);
  protected readonly aviso = signal('');
  private readonly errores = signal<Map<number, string[]>>(new Map());

  protected readonly erroresGenerales = computed(() => this.errores().get(-1) ?? []);
  protected readonly faltantes = computed(() =>
    CATALOGO.filter((c) => !this.bloques().some((b) => b.tipo === c.tipo)),
  );
  protected readonly paginaPrevia = computed<PaginaPublica>(() => ({
    gimnasio: this.sesion.gimnasio()?.nombre ?? '',
    tema: this.tema(),
    bloques: this.bloques().filter((b) => b.visible),
    publicada: true,
  }));
  protected readonly nombre = nombreDe;
  protected readonly esSuperadmin = computed(() =>
    (this.sesion.usuario()?.roles ?? []).includes('SUPERADMIN'),
  );
  protected readonly erroresTema = signal<string[]>([]);

  async ngOnInit(): Promise<void> {
    await Promise.all([this.cargar(), this.cargarFotos()]);
  }

  protected erroresDe(indice: number): string[] {
    return this.errores().get(indice) ?? [];
  }

  protected reemplazar(indice: number, bloque: Bloque): void {
    this.cambiar((lista) => lista.map((b, i) => (i === indice ? bloque : b)));
  }

  protected alternarVisible(indice: number): void {
    this.cambiar((lista) =>
      lista.map((b, i) => (i === indice ? { ...b, visible: !b.visible } : b)),
    );
  }

  protected mover(indice: number, delta: number): void {
    this.cambiar((lista) => {
      const copia = [...lista];
      const [bloque] = copia.splice(indice, 1);
      copia.splice(indice + delta, 0, bloque);
      return copia;
    });
  }

  protected quitar(indice: number): void {
    this.cambiar((lista) => lista.filter((_, i) => i !== indice));
  }

  protected agregar(evento: Event): void {
    const select = evento.target as HTMLSelectElement;
    const entrada = CATALOGO.find((c) => c.tipo === select.value);
    select.value = '';
    if (entrada) {
      this.cambiar((lista) => [...lista, entrada.nuevo()]);
    }
  }

  protected async guardar(): Promise<boolean> {
    this.ocupado.set(true);
    this.aviso.set('');
    try {
      const r = await this.servicio.guardar(this.bloques());
      if (r.tipo === 'errores') {
        this.errores.set(erroresPorBloque(r.errores));
        this.vistaPrevia.set(false);
        return false;
      }
      this.errores.set(new Map());
      this.sinGuardar.set(false);
      this.cambiosSinPublicar.set(true);
      this.aviso.set('Borrador guardado. El público todavía no lo ve.');
      return true;
    } catch {
      this.errores.set(new Map([[-1, ['No se pudo guardar. Probá de nuevo.']]]));
      return false;
    } finally {
      this.ocupado.set(false);
    }
  }

  /** Guarda (si hay cambios) y publica. */
  protected async publicar(): Promise<void> {
    if (this.sinGuardar() && !(await this.guardar())) {
      return;
    }
    this.ocupado.set(true);
    try {
      const r = await this.servicio.publicar();
      if (r.tipo === 'errores') {
        this.errores.set(erroresPorBloque(r.errores.map((e) => e.replace(/^borrador: /, ''))));
        return;
      }
      this.aviso.set('¡Publicada! Ya la ve todo el mundo.');
      this.cambiosSinPublicar.set(false);
      await this.cargar(false);
    } catch {
      this.errores.set(new Map([[-1, ['No se pudo publicar. Probá de nuevo.']]]));
    } finally {
      this.ocupado.set(false);
    }
  }

  protected ponerColor(campo: 'colorPrincipal' | 'colorSecundario', evento: Event): void {
    const valor = (evento.target as HTMLInputElement).value.toUpperCase();
    this.tema.update((t) => ({ ...t, [campo]: valor }));
  }

  protected ponerModo(modo: Modo): void {
    this.tema.update((t) => ({ ...t, modo }));
  }

  protected ponerLogo(id: string | null): void {
    this.tema.update((t) => ({ ...t, logo: id }));
  }

  /** Los colores y el logo se aplican enseguida en la página publicada (no pasan por el borrador). */
  protected async guardarTema(): Promise<void> {
    this.ocupado.set(true);
    this.erroresTema.set([]);
    try {
      const r = await this.servicio.guardarTema(this.tema());
      if (r.tipo === 'errores') {
        this.erroresTema.set(r.errores);
      } else {
        this.aviso.set('Colores y logo guardados: ya se ven en la página.');
        this.temaDeLaApp.usar({ tema: this.tema() }); // la app entera cambia de colores ya, sin recargar
      }
    } catch {
      this.erroresTema.set(['No se pudieron guardar los colores. Probá de nuevo.']);
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async cargarVersiones(): Promise<void> {
    this.versiones.set(await this.servicio.versiones());
  }

  /** Copia una versión anterior al borrador (no la publica: se revisa antes). */
  protected async restaurar(version: Version): Promise<void> {
    const r = await this.servicio.restaurar(version.id);
    if (r.tipo === 'errores') {
      this.errores.set(erroresPorBloque(r.errores));
      return;
    }
    await this.cargar(false);
    this.aviso.set(
      `Se copió al borrador la versión del ${version.publicadaEn}. Revisala y publicala.`,
    );
  }

  private cambiar(operacion: (lista: Bloque[]) => Bloque[]): void {
    this.bloques.update(operacion);
    this.sinGuardar.set(true);
    this.aviso.set('');
  }

  private async cargar(limpiarAviso = true): Promise<void> {
    const borrador = await this.servicio.borrador();
    this.bloques.set(borrador.contenido.bloques);
    this.tema.set(borrador.tema);
    this.publicadaEn.set(borrador.publicadaEn);
    this.cambiosSinPublicar.set(borrador.cambiosSinPublicar);
    this.sinGuardar.set(false);
    this.errores.set(new Map());
    if (limpiarAviso) {
      this.aviso.set('');
    }
  }

  private async cargarFotos(): Promise<void> {
    try {
      const todas = await this.fotosServicio.listar();
      this.fotos.set(todas.filter((f) => f.estado === 'LISTO' && f.visibilidad === 'PUBLICA'));
    } catch {
      this.fotos.set([]);
    }
  }
}
