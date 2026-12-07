import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CodigoDeTerminal, KioscoService, Terminal } from './kiosco.service';

/**
 * /kiosco/terminales (solo administrador, ADR-0016 §1): las tablets autorizadas como kiosco. Se crea una, aparece
 * un código de un solo uso para escribir en la tablet y, si se pierde, se revoca.
 */
@Component({
  selector: 'app-pagina-terminales',
  imports: [RouterLink],
  styles: `
    .fila {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
      padding: 0.6rem 0;
      border-bottom: 1px solid var(--borde);
      flex-wrap: wrap;
    }
    .codigo {
      font-size: 2rem;
      letter-spacing: 0.3rem;
      font-family: monospace;
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>
    <section class="tarjeta">
      <h2>Kiosco: tablets autorizadas</h2>
      <p class="secundario">
        En la tablet abrí <strong>/kiosco</strong> en este mismo dominio y escribí el código. Si una
        tablet se pierde, revocala: deja de funcionar al instante.
      </p>
      @if (codigo(); as c) {
        <div role="status">
          <p>Código para la tablet (vence a las {{ hora(c.venceMs) }}, sirve una sola vez):</p>
          <p class="codigo">{{ c.codigo.slice(0, 4) }}-{{ c.codigo.slice(4) }}</p>
        </div>
      }
      <form (submit)="$event.preventDefault(); crear()">
        <label
          >Nombre de la tablet
          <input
            name="nombre"
            maxlength="60"
            placeholder="Tablet de la entrada"
            [value]="nombre()"
            (input)="nombre.set(valor($event))"
        /></label>
        <button type="submit" [disabled]="!nombre().trim() || ocupado()">
          Crear y mostrar el código
        </button>
      </form>
      @for (t of terminales(); track t.id) {
        <div class="fila">
          <div>
            <strong>{{ t.nombre }}</strong>
            <div class="secundario">
              {{ textoEstado(t.estado) }}
              @if (t.ultimoUsoMs) {
                · última vez {{ fecha(t.ultimoUsoMs) }}
              }
            </div>
          </div>
          @if (t.estado !== 'REVOCADA') {
            <div>
              <button
                type="button"
                class="secundaria"
                [disabled]="ocupado()"
                (click)="nuevoCodigo(t)"
              >
                Código nuevo
              </button>
              <button type="button" class="secundaria" [disabled]="ocupado()" (click)="revocar(t)">
                Revocar
              </button>
            </div>
          }
        </div>
      } @empty {
        <p class="secundario">Todavía no hay tablets.</p>
      }
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
    </section>
  `,
})
export class PaginaTerminales implements OnInit {
  private readonly kiosco = inject(KioscoService);
  protected readonly terminales = signal<Terminal[]>([]);
  protected readonly codigo = signal<CodigoDeTerminal | null>(null);
  protected readonly nombre = signal('');
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected textoEstado(estado: Terminal['estado']): string {
    return { PENDIENTE: 'Esperando el código', ACTIVA: 'Activa', REVOCADA: 'Revocada' }[estado];
  }

  protected hora(ms: number): string {
    return new Date(ms).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
  }

  protected fecha(ms: number): string {
    return new Date(ms).toLocaleString('es-AR', { dateStyle: 'short', timeStyle: 'short' });
  }

  protected crear(): Promise<void> {
    return this.hacer(async () => {
      this.codigo.set(await this.kiosco.crearTerminal(this.nombre()));
      this.nombre.set('');
    });
  }

  protected nuevoCodigo(t: Terminal): Promise<void> {
    return this.hacer(async () => this.codigo.set(await this.kiosco.nuevoCodigo(t.id)));
  }

  protected revocar(t: Terminal): Promise<void> {
    return this.hacer(async () => {
      await this.kiosco.revocar(t.id);
      this.codigo.set(null);
      this.aviso.set(`${t.nombre} quedó revocada.`);
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    if (this.ocupado()) return;
    this.ocupado.set(true);
    this.aviso.set('');
    try {
      await accion();
      await this.cargar();
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }

  private async cargar(): Promise<void> {
    this.terminales.set(await this.kiosco.terminales());
  }
}
