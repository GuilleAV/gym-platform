import { Component, input, output } from '@angular/core';
import { Foto } from '../fotos/fotos.service';
import { urlFoto } from '../pagina-publica/pagina.modelos';

/**
 * Elegir fotos de la galería del gimnasio (solo las públicas y listas: son las únicas que acepta la página).
 * Con "multiple", cada clic suma o saca una foto y el orden es el de los clics.
 */
@Component({
  selector: 'app-selector-fotos',
  template: `
    @if (fotos().length === 0) {
      <p class="secundario">No hay fotos públicas todavía. Subilas desde "Fotos de la página".</p>
    }
    <div class="grilla-fotos">
      @for (f of fotos(); track f.id) {
        <button
          type="button"
          class="miniatura"
          [class.elegida]="elegidas().includes(f.id)"
          [attr.aria-pressed]="elegidas().includes(f.id)"
          (click)="alternar(f.id)"
        >
          <img [src]="url(f.id)" alt="" loading="lazy" />
          @if (multiple() && elegidas().includes(f.id)) {
            <span class="orden">{{ elegidas().indexOf(f.id) + 1 }}</span>
          }
        </button>
      }
    </div>
  `,
})
export class SelectorFotos {
  readonly fotos = input.required<Foto[]>();
  readonly elegidas = input<string[]>([]);
  readonly multiple = input(false);
  readonly maximo = input(30);
  readonly cambio = output<string[]>();

  protected readonly url = (id: string) => urlFoto(id, '320');

  protected alternar(id: string): void {
    const actuales = this.elegidas();
    if (!this.multiple()) {
      this.cambio.emit(actuales.includes(id) ? [] : [id]);
      return;
    }
    if (actuales.includes(id)) {
      this.cambio.emit(actuales.filter((f) => f !== id));
    } else if (actuales.length < this.maximo()) {
      this.cambio.emit([...actuales, id]);
    }
  }
}
