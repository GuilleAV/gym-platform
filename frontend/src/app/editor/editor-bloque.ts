import { Component, input, output, signal } from '@angular/core';
import { Foto } from '../fotos/fotos.service';
import { Bloque } from '../pagina-publica/pagina.modelos';
import { SelectorFotos } from './selector-fotos';

type Item = Record<string, string | null | undefined>;

/**
 * Los campos de UN bloque. No guarda nada: cada cambio emite el bloque nuevo y el editor decide (así es fácil de
 * probar y el bloque nunca queda a medias). Los largos máximos son los mismos que valida el backend.
 */
@Component({
  selector: 'app-editor-bloque',
  imports: [SelectorFotos],
  template: `
    @switch (bloque().tipo) {
      @case ('PORTADA') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        <label
          >Frase
          <input
            name="frase"
            maxlength="160"
            [value]="texto('frase')"
            (input)="poner('frase', $event)"
        /></label>
        <label
          >Texto del botón
          <input
            name="textoBoton"
            maxlength="30"
            [value]="texto('textoBoton')"
            (input)="poner('textoBoton', $event)"
        /></label>
        <p class="secundario">Fotos del carrusel (hasta 5, en el orden en que las elijas):</p>
        <app-selector-fotos
          [fotos]="fotos()"
          [elegidas]="lista('fotos')"
          [multiple]="true"
          [maximo]="5"
          (cambio)="ponerValor('fotos', $event)"
        />
        <!-- Cómo pasan las fotos (ADR-0017): opciones cerradas, cada gimnasio elige las suyas. -->
        <div class="opciones-carrusel">
          <label
            >Las fotos pasan
            <select name="movimiento" (change)="poner('movimiento', $event)">
              <option
                value="AUTOMATICO"
                [selected]="opcion('movimiento', 'AUTOMATICO') === 'AUTOMATICO'"
              >
                Solas
              </option>
              <option value="MANUAL" [selected]="opcion('movimiento', 'AUTOMATICO') === 'MANUAL'">
                Solo con el dedo o las flechas
              </option>
            </select>
          </label>
          <label
            >Efecto
            <select name="efecto" (change)="poner('efecto', $event)">
              <option value="FUNDIDO" [selected]="opcion('efecto', 'FUNDIDO') === 'FUNDIDO'">
                Fundido con zoom lento
              </option>
              <option value="DESLIZAR" [selected]="opcion('efecto', 'FUNDIDO') === 'DESLIZAR'">
                Deslizar
              </option>
            </select>
          </label>
          <label
            >Velocidad
            <select name="velocidad" (change)="poner('velocidad', $event)">
              <option value="LENTA" [selected]="opcion('velocidad', 'NORMAL') === 'LENTA'">
                Lenta (9 s)
              </option>
              <option value="NORMAL" [selected]="opcion('velocidad', 'NORMAL') === 'NORMAL'">
                Normal (6 s)
              </option>
              <option value="RAPIDA" [selected]="opcion('velocidad', 'NORMAL') === 'RAPIDA'">
                Rápida (4 s)
              </option>
            </select>
          </label>
        </div>
      }
      @case ('QUIENES_SOMOS') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Quiénes somos"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        <label
          >Texto
          <textarea
            name="texto"
            rows="5"
            maxlength="2000"
            [value]="texto('texto')"
            (input)="poner('texto', $event)"
          ></textarea>
        </label>
        <button type="button" class="secundaria" (click)="abrirFotos.set(!abrirFotos())">
          Foto (opcional)
        </button>
        @if (abrirFotos()) {
          <app-selector-fotos
            [fotos]="fotos()"
            [elegidas]="unaFoto('foto')"
            (cambio)="ponerValor('foto', $event[0] ?? null)"
          />
        }
      }
      @case ('ACTIVIDADES') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Actividades"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        @for (item of items('items'); track $index; let i = $index) {
          <fieldset class="item">
            <label
              >Nombre
              <input
                name="nombre"
                maxlength="80"
                [value]="item['nombre'] ?? ''"
                (input)="ponerItem('items', i, 'nombre', $event)"
            /></label>
            <label
              >Descripción
              <input
                name="descripcion"
                maxlength="300"
                [value]="item['descripcion'] ?? ''"
                (input)="ponerItem('items', i, 'descripcion', $event)"
            /></label>
            <button type="button" class="secundaria" (click)="quitarItem('items', i)">
              Quitar
            </button>
          </fieldset>
        }
        <button type="button" class="secundaria" (click)="agregarItem('items', { nombre: '' }, 12)">
          + Actividad
        </button>
      }
      @case ('HORARIOS') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Horarios"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        @for (fila of items('filas'); track $index; let i = $index) {
          <fieldset class="item en-fila">
            <label
              >Días
              <input
                name="dias"
                maxlength="40"
                placeholder="Lunes a viernes"
                [value]="fila['dias'] ?? ''"
                (input)="ponerItem('filas', i, 'dias', $event)"
            /></label>
            <label
              >Horario
              <input
                name="horario"
                maxlength="60"
                placeholder="7 a 23 h"
                [value]="fila['horario'] ?? ''"
                (input)="ponerItem('filas', i, 'horario', $event)"
            /></label>
            <button type="button" class="secundaria" (click)="quitarItem('filas', i)">
              Quitar
            </button>
          </fieldset>
        }
        <button
          type="button"
          class="secundaria"
          (click)="agregarItem('filas', { dias: '', horario: '' }, 20)"
        >
          + Franja
        </button>
      }
      @case ('PLANES') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Planes y precios"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        @for (plan of items('items'); track $index; let i = $index) {
          <fieldset class="item">
            <label
              >Nombre
              <input
                name="nombre"
                maxlength="80"
                [value]="plan['nombre'] ?? ''"
                (input)="ponerItem('items', i, 'nombre', $event)"
            /></label>
            <label
              >Precio
              <input
                name="precio"
                maxlength="40"
                placeholder="$25.000 por mes"
                [value]="plan['precio'] ?? ''"
                (input)="ponerItem('items', i, 'precio', $event)"
            /></label>
            <label
              >Qué incluye
              <input
                name="incluye"
                maxlength="300"
                [value]="plan['incluye'] ?? ''"
                (input)="ponerItem('items', i, 'incluye', $event)"
            /></label>
            <button type="button" class="secundaria" (click)="quitarItem('items', i)">
              Quitar
            </button>
          </fieldset>
        }
        <button
          type="button"
          class="secundaria"
          (click)="agregarItem('items', { nombre: '', precio: '' }, 8)"
        >
          + Plan
        </button>
      }
      @case ('PROFESORES') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Profesores"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        @for (profe of items('items'); track $index; let i = $index) {
          <fieldset class="item">
            <label
              >Nombre
              <input
                name="nombre"
                maxlength="80"
                [value]="profe['nombre'] ?? ''"
                (input)="ponerItem('items', i, 'nombre', $event)"
            /></label>
            <label
              >Especialidad
              <input
                name="especialidad"
                maxlength="80"
                [value]="profe['especialidad'] ?? ''"
                (input)="ponerItem('items', i, 'especialidad', $event)"
            /></label>
            <button type="button" class="secundaria" (click)="quitarItem('items', i)">
              Quitar
            </button>
          </fieldset>
        }
        <button type="button" class="secundaria" (click)="agregarItem('items', { nombre: '' }, 20)">
          + Profesor
        </button>
      }
      @case ('GALERIA') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Galería"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        <p class="secundario">
          Elegí las fotos (hasta 30), en el orden en que querés que aparezcan:
        </p>
        <app-selector-fotos
          [fotos]="fotos()"
          [elegidas]="lista('fotos')"
          [multiple]="true"
          [maximo]="30"
          (cambio)="ponerValor('fotos', $event)"
        />
      }
      @case ('CONTACTO') {
        <label
          >Título
          <input
            name="titulo"
            maxlength="80"
            placeholder="Contacto"
            [value]="texto('titulo')"
            (input)="poner('titulo', $event)"
        /></label>
        <label
          >Dirección
          <input
            name="direccion"
            maxlength="200"
            [value]="texto('direccion')"
            (input)="poner('direccion', $event)"
        /></label>
        <label
          >WhatsApp (con código de país)
          <input
            name="whatsapp"
            inputmode="tel"
            placeholder="5491155551234"
            [value]="texto('whatsapp')"
            (input)="poner('whatsapp', $event)"
        /></label>
        <label
          >Instagram (solo el usuario)
          <input
            name="instagram"
            placeholder="gymnorte"
            [value]="texto('instagram')"
            (input)="poner('instagram', $event)"
        /></label>
        <label
          >Horario de atención
          <input
            name="horarioAtencion"
            maxlength="200"
            [value]="texto('horarioAtencion')"
            (input)="poner('horarioAtencion', $event)"
        /></label>
      }
    }
  `,
})
export class EditorBloque {
  readonly bloque = input.required<Bloque>();
  readonly fotos = input.required<Foto[]>();
  readonly cambio = output<Bloque>();
  protected readonly abrirFotos = signal(false);

  private get datos(): Record<string, unknown> {
    return this.bloque() as unknown as Record<string, unknown>;
  }

  protected texto(campo: string): string {
    return (this.datos[campo] as string | null | undefined) ?? '';
  }

  protected lista(campo: string): string[] {
    return (this.datos[campo] as string[] | undefined) ?? [];
  }

  protected unaFoto(campo: string): string[] {
    const valor = this.datos[campo] as string | null | undefined;
    return valor ? [valor] : [];
  }

  protected items(campo: string): Item[] {
    return (this.datos[campo] as Item[] | undefined) ?? [];
  }

  /** El valor elegido de una opción del bloque, o el de por defecto si todavía no se eligió. */
  protected opcion(campo: string, porDefecto: string): string {
    return this.texto(campo) || porDefecto;
  }

  protected poner(campo: string, evento: Event): void {
    this.ponerValor(campo, (evento.target as HTMLInputElement).value);
  }

  protected ponerValor(campo: string, valor: unknown): void {
    this.cambio.emit({ ...this.datos, [campo]: valor } as unknown as Bloque);
  }

  protected ponerItem(campo: string, indice: number, propiedad: string, evento: Event): void {
    const valor = (evento.target as HTMLInputElement).value;
    this.ponerValor(
      campo,
      this.items(campo).map((item, i) => (i === indice ? { ...item, [propiedad]: valor } : item)),
    );
  }

  protected agregarItem(campo: string, nuevo: Item, maximo: number): void {
    if (this.items(campo).length < maximo) {
      this.ponerValor(campo, [...this.items(campo), nuevo]);
    }
  }

  protected quitarItem(campo: string, indice: number): void {
    this.ponerValor(
      campo,
      this.items(campo).filter((_, i) => i !== indice),
    );
  }
}
