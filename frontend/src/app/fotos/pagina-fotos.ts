import {
  Component,
  DestroyRef,
  InjectionToken,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Foto, FotosService } from './fotos.service';

/** Cada cuánto se revisa si terminaron de procesarse las fotos. Un token para que los tests lo acorten. */
export const ESPERA_ENTRE_REVISIONES_MS = new InjectionToken<number>('esperaEntreRevisiones', {
  providedIn: 'root',
  factory: () => 2000,
});

/** Cómo va cada archivo elegido para subir. */
interface Subida {
  nombre: string;
  estado: 'esperando' | 'subiendo' | 'listo' | 'error';
  mensaje?: string;
}

/**
 * /fotos: las fotos de la página del gimnasio, para el diseñador (y el superadmin).
 *
 * Se pueden elegir varias a la vez: se suben de a una (el servidor igual las procesa de a una). Mientras alguna se
 * está procesando, la lista se refresca sola cada 2 segundos y se deja de preguntar cuando terminan todas.
 */
@Component({
  selector: 'app-pagina-fotos',
  imports: [RouterLink],
  template: `
    <a routerLink="/ingresar" class="volver">Volver</a>

    <section class="tarjeta">
      <h2>Subir fotos</h2>
      <p class="secundario">
        Subilas como salen del celular o la cámara (JPG, PNG o WebP, hasta 20 MB). Se generan
        versiones livianas para que la página cargue rápido, y se borran los datos ocultos de la
        foto, como la ubicación.
      </p>
      <label class="en-linea">
        <input
          type="checkbox"
          name="privada"
          [checked]="privada()"
          (change)="privada.set(!privada())"
        />
        Privada (no aparece en la página pública)
      </label>
      <input
        type="file"
        name="archivos"
        accept="image/jpeg,image/png,image/webp"
        multiple
        [disabled]="subiendo()"
        (change)="alElegir($event)"
      />
      @for (s of subidas(); track $index) {
        <p [class]="s.estado === 'error' ? 'error' : 'secundario'">
          {{ s.nombre }}: {{ textoSubida[s.estado] }}{{ s.mensaje ? ' — ' + s.mensaje : '' }}
        </p>
      }
    </section>

    <section class="tarjeta">
      <h2>Fotos ({{ fotos().length }})</h2>
      @if (errorLista()) {
        <p class="error" role="alert">{{ errorLista() }}</p>
      }
      <div class="grilla-fotos">
        @for (f of fotos(); track f.id) {
          <figure class="foto">
            @switch (f.estado) {
              @case ('LISTO') {
                <img
                  [src]="servicio.url(f.id, '320')"
                  [alt]="'Foto ' + f.ancho + '×' + f.alto"
                  loading="lazy"
                />
              }
              @case ('ERROR') {
                <div class="foto-estado error">{{ f.error || 'No se pudo procesar' }}</div>
              }
              @default {
                <div class="foto-estado secundario">Procesando…</div>
              }
            }
            <figcaption>
              @if (f.visibilidad === 'PRIVADA') {
                <span class="secundario">Privada · </span>
              }
              @if (f.ancho) {
                <span class="secundario">{{ f.ancho }}×{{ f.alto }}</span>
              }
              @if (aBorrar() === f.id) {
                <button type="button" (click)="borrar(f)">Sí, borrar</button>
                <button type="button" class="secundaria" (click)="aBorrar.set(null)">No</button>
              } @else {
                <button type="button" class="secundaria" (click)="aBorrar.set(f.id)">Borrar</button>
              }
            </figcaption>
          </figure>
        } @empty {
          <p class="secundario">Todavía no hay fotos.</p>
        }
      </div>
    </section>
  `,
})
export class PaginaFotos implements OnInit {
  protected readonly servicio = inject(FotosService);
  private readonly espera = inject(ESPERA_ENTRE_REVISIONES_MS);

  protected readonly fotos = signal<Foto[]>([]);
  protected readonly subidas = signal<Subida[]>([]);
  protected readonly privada = signal(false);
  protected readonly errorLista = signal('');
  /** La foto que pidió borrar: se confirma con un segundo clic (sin ventanitas del navegador). */
  protected readonly aBorrar = signal<string | null>(null);
  protected readonly subiendo = computed(() =>
    this.subidas().some((s) => s.estado === 'subiendo' || s.estado === 'esperando'),
  );
  protected readonly textoSubida: Record<Subida['estado'], string> = {
    esperando: 'en espera',
    subiendo: 'subiendo…',
    listo: 'subida, procesando',
    error: 'no se pudo subir',
  };

  private revision: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    // Al salir de la pantalla se cancela la revisión pendiente: si no, seguiría preguntando para siempre.
    inject(DestroyRef).onDestroy(() => this.cancelarRevision());
  }

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected async alElegir(evento: Event): Promise<void> {
    const input = evento.target as HTMLInputElement;
    const archivos = Array.from(input.files ?? []);
    input.value = ''; // así se puede volver a elegir el mismo archivo
    if (archivos.length === 0) {
      return;
    }
    this.subidas.set(archivos.map((a) => ({ nombre: a.name, estado: 'esperando' })));
    for (let i = 0; i < archivos.length; i++) {
      this.actualizar(i, { estado: 'subiendo' });
      const r = await this.servicio.subir(archivos[i], !this.privada());
      this.actualizar(
        i,
        r.tipo === 'ok' ? { estado: 'listo' } : { estado: 'error', mensaje: r.mensaje },
      );
    }
    await this.cargar();
  }

  protected async borrar(foto: Foto): Promise<void> {
    this.aBorrar.set(null);
    try {
      await this.servicio.borrar(foto.id);
      this.fotos.update((lista) => lista.filter((f) => f.id !== foto.id));
    } catch {
      this.errorLista.set('No se pudo borrar la foto. Probá de nuevo.');
    }
  }

  private actualizar(indice: number, cambios: Partial<Subida>): void {
    this.subidas.update((lista) => lista.map((s, i) => (i === indice ? { ...s, ...cambios } : s)));
  }

  private async cargar(): Promise<void> {
    this.cancelarRevision();
    try {
      this.fotos.set(await this.servicio.listar());
      this.errorLista.set('');
    } catch {
      this.errorLista.set('No se pudieron cargar las fotos.');
      return;
    }
    if (this.fotos().some((f) => f.estado === 'PROCESANDO' || f.estado === 'EN_PROCESO')) {
      this.revision = setTimeout(() => this.cargar(), this.espera);
    }
  }

  private cancelarRevision(): void {
    if (this.revision !== null) {
      clearTimeout(this.revision);
      this.revision = null;
    }
  }
}
