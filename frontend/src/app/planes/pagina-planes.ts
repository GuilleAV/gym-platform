import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  DetallePlan,
  Plan,
  PlanesService,
  ResultadoPlan,
  TipoPlan,
  fechaCorta,
  hoyIso,
  leerMonto,
  pesos,
} from './planes.service';

/** Los campos del alta, para mostrar cada error del backend al lado de su campo. */
const CAMPOS = [
  'nombre',
  'descripcion',
  'tipo',
  'clases',
  'vigenciaDias',
  'precio',
  'vigenteDesde',
];

/**
 * /planes (solo administrador, ADR-0018): lo que vende el gimnasio y sus precios.
 *
 * <p>Un aumento nunca cambia lo ya cobrado: se programa desde una fecha (hoy o después) y queda en el historial. Un
 * aumento que todavía no empezó se puede cancelar; uno que ya rige, no. Las acciones que no se deshacen fácil
 * (desactivar, cancelar un aumento) piden un segundo clic, sin ventanitas del navegador.</p>
 */
@Component({
  selector: 'app-pagina-planes',
  imports: [RouterLink],
  styles: `
    .plan {
      border-top: 1px solid var(--borde);
      padding: 0.85rem 0;
    }
    .cabecera {
      display: flex;
      justify-content: space-between;
      align-items: start;
      gap: 0.75rem;
      flex-wrap: wrap;
    }
    .precio {
      font-size: 1.25rem;
      font-weight: 600;
    }
    .acciones {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      align-items: end;
    }
    .etiqueta {
      display: inline-block;
      font-size: 0.8rem;
      padding: 0.1rem 0.5rem;
      border: 1px solid var(--borde);
      border-radius: 999px;
      margin-left: 0.4rem;
    }
    .historial {
      width: 100%;
      border-collapse: collapse;
      margin: 0.5rem 0;
    }
    .historial th,
    .historial td {
      text-align: left;
      padding: 0.4rem 0.25rem;
      border-bottom: 1px solid var(--borde);
    }
    .tipo {
      display: flex;
      gap: 1rem;
      border: none;
      padding: 0;
      margin: 0 0 0.75rem;
    }
    .tipo label {
      display: flex;
      gap: 0.35rem;
      align-items: center;
    }
    .grilla {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr));
      gap: 0 1rem;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>

    <section class="tarjeta">
      <div class="cabecera">
        <h2>Planes y precios</h2>
        <button type="button" (click)="alternarAlta()" [attr.aria-expanded]="mostrarAlta()">
          {{ mostrarAlta() ? 'Cerrar' : 'Nuevo plan' }}
        </button>
      </div>
      <p class="secundario">
        Un aumento se programa desde una fecha y no cambia lo que ya se cobró. Para cambiar las
        clases o los días de un paquete, creá un plan nuevo y desactivá el viejo.
      </p>

      @if (mostrarAlta()) {
        <form (submit)="$event.preventDefault(); crear()" aria-label="Nuevo plan" novalidate>
          @if (erroresGenerales().length) {
            <div role="alert">
              @for (e of erroresGenerales(); track e) {
                <p class="error">{{ e }}</p>
              }
            </div>
          }
          <fieldset class="tipo">
            <legend>Tipo</legend>
            <label
              ><input
                type="radio"
                name="tipo"
                value="MENSUAL"
                [checked]="tipo() === 'MENSUAL'"
                (change)="tipo.set('MENSUAL')"
              />Mensual (cuota por mes)</label
            >
            <label
              ><input
                type="radio"
                name="tipo"
                value="PAQUETE"
                [checked]="tipo() === 'PAQUETE'"
                (change)="tipo.set('PAQUETE')"
              />Paquete de clases</label
            >
          </fieldset>
          <label
            >Nombre
            <input
              name="nombre"
              maxlength="80"
              placeholder="Libre, Funcional, Personalizado 8 clases…"
              [value]="nombre()"
              (input)="nombre.set(valor($event))"
              [attr.aria-describedby]="errorDe('nombre') ? 'error-nombre' : null"
          /></label>
          @if (errorDe('nombre'); as e) {
            <p class="error" id="error-nombre">{{ e }}</p>
          }
          <label
            >Descripción (opcional)
            <input
              name="descripcion"
              maxlength="500"
              [value]="descripcion()"
              (input)="descripcion.set(valor($event))"
          /></label>
          @if (tipo() === 'PAQUETE') {
            <div class="grilla">
              <label
                >Cantidad de clases
                <input
                  name="clases"
                  type="number"
                  min="1"
                  max="999"
                  inputmode="numeric"
                  [value]="clases()"
                  (input)="clases.set(valor($event))"
                  [attr.aria-describedby]="errorDe('clases') ? 'error-clases' : null"
              /></label>
              <label
                >Días para usarlas
                <input
                  name="vigenciaDias"
                  type="number"
                  min="1"
                  max="3660"
                  inputmode="numeric"
                  [value]="dias()"
                  (input)="dias.set(valor($event))"
                  [attr.aria-describedby]="errorDe('vigenciaDias') ? 'error-dias' : null"
              /></label>
            </div>
            @if (errorDe('clases'); as e) {
              <p class="error" id="error-clases">{{ e }}</p>
            }
            @if (errorDe('vigenciaDias'); as e) {
              <p class="error" id="error-dias">{{ e }}</p>
            }
          }
          <div class="grilla">
            <label
              >Precio
              <input
                name="precio"
                inputmode="decimal"
                placeholder="30.000"
                [value]="precio()"
                (input)="precio.set(valor($event))"
                [attr.aria-describedby]="errorDe('precio') ? 'error-precio' : null"
            /></label>
            <label
              >Rige desde
              <input
                name="vigenteDesde"
                type="date"
                [min]="primeroDelMes"
                [value]="desde()"
                (input)="desde.set(valor($event))"
                [attr.aria-describedby]="errorDe('vigenteDesde') ? 'error-desde' : null"
            /></label>
          </div>
          @if (errorDe('precio'); as e) {
            <p class="error" id="error-precio">{{ e }}</p>
          }
          @if (errorDe('vigenteDesde'); as e) {
            <p class="error" id="error-desde">{{ e }}</p>
          }
          <button type="submit" [disabled]="ocupado()">Crear plan</button>
        </form>
      }

      <label class="secundario"
        ><input
          type="checkbox"
          name="verInactivos"
          [checked]="verInactivos()"
          (change)="alternarInactivos()"
        />
        Mostrar también los desactivados</label
      >

      @if (aviso()) {
        <p class="aviso" role="status">{{ aviso() }}</p>
      }

      @for (p of planes(); track p.id) {
        <article class="plan" [attr.aria-label]="p.nombre">
          <div class="cabecera">
            <div>
              @if (editando() === p.id) {
                <form
                  (submit)="$event.preventDefault(); guardarEdicion(p)"
                  aria-label="Editar plan"
                >
                  <label
                    >Nombre
                    <input
                      name="editarNombre"
                      maxlength="80"
                      [value]="editarNombre()"
                      (input)="editarNombre.set(valor($event))"
                  /></label>
                  <label
                    >Descripción
                    <input
                      name="editarDescripcion"
                      maxlength="500"
                      [value]="editarDescripcion()"
                      (input)="editarDescripcion.set(valor($event))"
                  /></label>
                  <div class="acciones">
                    <button type="submit" [disabled]="ocupado()">Guardar</button>
                    <button type="button" class="secundaria" (click)="editando.set(null)">
                      Cancelar
                    </button>
                  </div>
                </form>
              } @else {
                <strong>{{ p.nombre }}</strong>
                <span class="etiqueta">{{ textoTipo(p) }}</span>
                @if (!p.activo) {
                  <span class="etiqueta">Desactivado</span>
                }
                @if (p.descripcion) {
                  <div class="secundario">{{ p.descripcion }}</div>
                }
              }
            </div>
            <div>
              @if (p.precioActual !== null) {
                <div class="precio">{{ pesos(p.precioActual) }}</div>
              } @else {
                <div class="secundario">Todavía no rige</div>
              }
              @if (p.proximoPrecio; as prox) {
                <div class="secundario">
                  Desde el {{ fechaCorta(prox.vigenteDesde) }}: {{ pesos(prox.precio) }}
                </div>
              }
            </div>
          </div>
          <div class="acciones">
            <button
              type="button"
              class="secundaria"
              [attr.aria-expanded]="abierto() === p.id"
              (click)="alternarDetalle(p)"
            >
              {{ abierto() === p.id ? 'Ocultar precios' : 'Precios' }}
            </button>
            <button type="button" class="secundaria" (click)="empezarEdicion(p)">Editar</button>
            @if (p.activo) {
              <button
                type="button"
                class="secundaria"
                [disabled]="ocupado()"
                (click)="desactivar(p)"
              >
                {{
                  confirmando() === 'desactivar-' + p.id
                    ? '¿Seguro? Tocá de nuevo para desactivar'
                    : 'Desactivar'
                }}
              </button>
            } @else {
              <button type="button" class="secundaria" [disabled]="ocupado()" (click)="activar(p)">
                Activar
              </button>
            }
          </div>

          @if (abierto() === p.id && detalle(); as d) {
            <table class="historial">
              <caption class="secundario">
                Historial de precios
              </caption>
              <thead>
                <tr>
                  <th scope="col">Desde</th>
                  <th scope="col">Precio</th>
                  <th scope="col">Estado</th>
                  <th scope="col">Acción</th>
                </tr>
              </thead>
              <tbody>
                @for (precio of d.precios; track precio.id) {
                  <tr>
                    <td>{{ fechaCorta(precio.vigenteDesde) }}</td>
                    <td>{{ pesos(precio.precio) }}</td>
                    <td>
                      {{
                        precio.vigente ? 'Rige hoy' : precio.cancelable ? 'Programado' : 'Anterior'
                      }}
                    </td>
                    <td>
                      @if (precio.cancelable) {
                        <button
                          type="button"
                          class="secundaria"
                          [disabled]="ocupado()"
                          (click)="cancelarPrecio(d, precio.id)"
                        >
                          {{
                            confirmando() === 'cancelar-' + precio.id
                              ? '¿Seguro? Tocá de nuevo'
                              : 'Cancelar aumento'
                          }}
                        </button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
            <form
              class="acciones"
              (submit)="$event.preventDefault(); programar(d)"
              aria-label="Programar un precio nuevo"
            >
              <label
                >Precio nuevo
                <input
                  name="nuevoPrecio"
                  inputmode="decimal"
                  [value]="nuevoPrecio()"
                  (input)="nuevoPrecio.set(valor($event))"
              /></label>
              <label
                >Desde
                <input
                  name="nuevoDesde"
                  type="date"
                  [min]="hoy"
                  [value]="nuevoDesde()"
                  (input)="nuevoDesde.set(valor($event))"
              /></label>
              <button type="submit" [disabled]="ocupado()">Programar</button>
            </form>
            @for (e of erroresPrecio(); track e) {
              <p class="error" role="alert">{{ e }}</p>
            }
          }
        </article>
      } @empty {
        <p class="secundario">Todavía no hay planes. Creá el primero con "Nuevo plan".</p>
      }
    </section>
  `,
})
export class PaginaPlanes implements OnInit {
  private readonly servicio = inject(PlanesService);

  protected readonly pesos = pesos;
  protected readonly fechaCorta = fechaCorta;
  protected readonly hoy = hoyIso();
  /** Un plan nuevo puede regir desde el primero del mes (los aumentos, desde hoy). */
  protected readonly primeroDelMes = this.hoy.slice(0, 8) + '01';

  protected readonly planes = signal<Plan[]>([]);
  protected readonly verInactivos = signal(false);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  /** Qué acción espera el segundo clic: 'desactivar-3', 'cancelar-12'… */
  protected readonly confirmando = signal<string | null>(null);

  // Alta
  protected readonly mostrarAlta = signal(false);
  protected readonly tipo = signal<TipoPlan>('MENSUAL');
  protected readonly nombre = signal('');
  protected readonly descripcion = signal('');
  protected readonly clases = signal('');
  protected readonly dias = signal('');
  protected readonly precio = signal('');
  protected readonly desde = signal(this.hoy);
  protected readonly errores = signal<string[]>([]);

  // Edición
  protected readonly editando = signal<number | null>(null);
  protected readonly editarNombre = signal('');
  protected readonly editarDescripcion = signal('');

  // Historial y aumentos
  protected readonly abierto = signal<number | null>(null);
  protected readonly detalle = signal<DetallePlan | null>(null);
  protected readonly nuevoPrecio = signal('');
  protected readonly nuevoDesde = signal('');
  protected readonly erroresPrecio = signal<string[]>([]);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected textoTipo(p: Plan): string {
    return p.tipo === 'MENSUAL' ? 'Mensual' : `${p.clases} clases · ${p.vigenciaDias} días`;
  }

  /** El error del backend para ese campo ("precio: hasta 2 decimales"), sin el nombre técnico adelante. */
  protected errorDe(campo: string): string | null {
    const e = this.errores().find((x) => x.startsWith(campo + ':') || x.startsWith(campo + ' '));
    return e ? e.substring(e.indexOf(':') + 1).trim() : null;
  }

  protected erroresGenerales(): string[] {
    return this.errores().filter(
      (e) => !CAMPOS.some((c) => e.startsWith(c + ':') || e.startsWith(c + ' ')),
    );
  }

  protected alternarAlta(): void {
    this.mostrarAlta.update((v) => !v);
    this.errores.set([]);
  }

  protected async alternarInactivos(): Promise<void> {
    this.verInactivos.update((v) => !v);
    await this.cargar();
  }

  protected crear(): Promise<void> {
    return this.hacer(async () => {
      const monto = leerMonto(this.precio());
      if (monto === null) {
        this.errores.set(['precio: escribí un número, por ejemplo 30.000 o 30000,50']);
        return;
      }
      const paquete = this.tipo() === 'PAQUETE';
      const r = await this.servicio.crear({
        nombre: this.nombre().trim(),
        descripcion: this.descripcion().trim() || null,
        tipo: this.tipo(),
        clases: paquete ? this.entero(this.clases()) : null,
        vigenciaDias: paquete ? this.entero(this.dias()) : null,
        precio: monto,
        vigenteDesde: this.desde() || null,
      });
      if (this.fallo(r, (errores) => this.errores.set(errores))) return;
      this.aviso.set(`Listo: se creó "${this.nombre().trim()}".`);
      this.limpiarAlta();
      await this.cargar();
    });
  }

  protected empezarEdicion(p: Plan): void {
    this.editando.set(p.id);
    this.editarNombre.set(p.nombre);
    this.editarDescripcion.set(p.descripcion ?? '');
  }

  protected guardarEdicion(p: Plan): Promise<void> {
    return this.hacer(async () => {
      const r = await this.servicio.editar(
        p.id,
        this.editarNombre().trim(),
        this.editarDescripcion().trim() || null,
      );
      if (this.fallo(r, (errores) => this.aviso.set(errores.join(' · ')))) return;
      this.editando.set(null);
      this.aviso.set('Listo: se guardaron los cambios.');
      await this.cargar();
    });
  }

  protected desactivar(p: Plan): Promise<void> {
    if (!this.pedirConfirmacion('desactivar-' + p.id)) return Promise.resolve();
    return this.hacer(async () => {
      const r = await this.servicio.cambiarActivo(p.id, false);
      if (this.fallo(r, (errores) => this.aviso.set(errores.join(' · ')))) return;
      this.aviso.set(`"${p.nombre}" quedó desactivado: ya no se ofrece, lo vendido sigue igual.`);
      await this.cargar();
    });
  }

  protected activar(p: Plan): Promise<void> {
    return this.hacer(async () => {
      const r = await this.servicio.cambiarActivo(p.id, true);
      if (this.fallo(r, (errores) => this.aviso.set(errores.join(' · ')))) return;
      this.aviso.set(`"${p.nombre}" está activo otra vez.`);
      await this.cargar();
    });
  }

  protected async alternarDetalle(p: Plan): Promise<void> {
    if (this.abierto() === p.id) {
      this.abierto.set(null);
      return;
    }
    this.abierto.set(p.id);
    this.detalle.set(null);
    this.nuevoPrecio.set('');
    this.nuevoDesde.set('');
    this.erroresPrecio.set([]);
    await this.recargarDetalle(p.id);
  }

  protected programar(d: DetallePlan): Promise<void> {
    return this.hacer(async () => {
      const monto = leerMonto(this.nuevoPrecio());
      if (monto === null || !this.nuevoDesde()) {
        this.erroresPrecio.set(['Completá el precio nuevo y desde qué día rige.']);
        return;
      }
      const desde = this.nuevoDesde();
      const r = await this.servicio.programarPrecio(d.plan.id, monto, desde);
      if (this.fallo(r, (errores) => this.erroresPrecio.set(errores))) return;
      this.erroresPrecio.set([]);
      this.nuevoPrecio.set('');
      this.nuevoDesde.set('');
      this.aviso.set(`Listo: ${pesos(monto)} desde el ${fechaCorta(desde)}.`);
      await this.cargar();
      await this.recargarDetalle(d.plan.id);
    });
  }

  protected cancelarPrecio(d: DetallePlan, precioId: number): Promise<void> {
    if (!this.pedirConfirmacion('cancelar-' + precioId)) return Promise.resolve();
    return this.hacer(async () => {
      const r = await this.servicio.cancelarPrecio(d.plan.id, precioId);
      if (this.fallo(r, (errores) => this.erroresPrecio.set(errores))) return;
      this.aviso.set('Listo: se canceló el aumento.');
      await this.cargar();
      await this.recargarDetalle(d.plan.id);
    });
  }

  // ------------------------------------------------------------------ auxiliares

  /** Primer clic: marca la acción y devuelve false. Segundo clic sobre la misma: true. */
  private pedirConfirmacion(clave: string): boolean {
    if (this.confirmando() === clave) {
      this.confirmando.set(null);
      return true;
    }
    this.confirmando.set(clave);
    return false;
  }

  /** true si la operación no salió bien (y ya se mostró el motivo). */
  private fallo(r: ResultadoPlan, mostrar: (errores: string[]) => void): boolean {
    switch (r.tipo) {
      case 'ok':
        return false;
      case 'errores':
        mostrar(r.errores);
        return true;
      case 'conflicto':
        mostrar([r.mensaje]);
        return true;
      case 'no-encontrado':
        mostrar(['Ese plan ya no existe. Recargá la página.']);
        return true;
    }
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.aviso.set('');
    try {
      await accion();
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    this.planes.set(await this.servicio.listar(this.verInactivos()));
  }

  private async recargarDetalle(id: number): Promise<void> {
    this.detalle.set(await this.servicio.detalle(id));
  }

  private entero(texto: string): number | null {
    return /^\d+$/.test(texto.trim()) ? Number(texto.trim()) : null;
  }

  private limpiarAlta(): void {
    this.nombre.set('');
    this.descripcion.set('');
    this.clases.set('');
    this.dias.set('');
    this.precio.set('');
    this.desde.set(this.hoy);
    this.tipo.set('MENSUAL');
    this.errores.set([]);
    this.mostrarAlta.set(false);
  }
}
