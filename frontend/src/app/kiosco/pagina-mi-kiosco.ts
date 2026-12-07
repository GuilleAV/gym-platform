import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { KioscoService, MiKiosco } from './kiosco.service';

/**
 * /mi-kiosco: el alumno elige su PIN de 6 números, su alias y si quiere aparecer en el tablero de la tablet del
 * gimnasio (ADR-0016). Aparecer es opcional: es un dato personal y se pide el consentimiento explícito.
 */
@Component({
  selector: 'app-pagina-mi-kiosco',
  imports: [RouterLink],
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>
    <form class="tarjeta" (submit)="$event.preventDefault(); guardar()">
      <h2>Mi kiosco</h2>
      <p class="secundario">
        Con tu DNI y este PIN marcás tu entrada y ves tu rutina en la tablet del gimnasio, sin tu
        contraseña.
      </p>
      @if (datos(); as d) {
        <label
          >{{
            d.tienePin ? 'PIN nuevo (dejalo vacío para no cambiarlo)' : 'Elegí tu PIN (6 números)'
          }}
          <input
            name="pin"
            type="password"
            inputmode="numeric"
            maxlength="6"
            autocomplete="new-password"
            [value]="pin()"
            (input)="pin.set(valor($event))"
        /></label>
        <label
          >Repetí el PIN
          <input
            name="pin2"
            type="password"
            inputmode="numeric"
            maxlength="6"
            autocomplete="new-password"
            [value]="pin2()"
            (input)="pin2.set(valor($event))"
        /></label>
        <label
          >Cómo te ven en el tablero
          <input name="alias" maxlength="20" [value]="alias()" (input)="alias.set(valor($event))" />
        </label>
        <label>
          <input
            type="checkbox"
            name="visible"
            [checked]="visible()"
            (change)="visible.set(marcado($event))"
          />
          Acepto aparecer con este nombre en el tablero de presentes de la tablet
        </label>
        <p class="secundario">
          Si no lo aceptás, igual podés usar el kiosco: no aparecés en el tablero y entrás con tu
          DNI.
        </p>
        @if (errores().length) {
          <ul class="error" role="alert">
            @for (e of errores(); track e) {
              <li>{{ e }}</li>
            }
          </ul>
        }
        <button type="submit" [disabled]="ocupado() || (!d.tienePin && !pin())">Guardar</button>
      }
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
    </form>
  `,
})
export class PaginaMiKiosco implements OnInit {
  private readonly kiosco = inject(KioscoService);
  protected readonly datos = signal<MiKiosco | null>(null);
  protected readonly pin = signal('');
  protected readonly pin2 = signal('');
  protected readonly alias = signal('');
  protected readonly visible = signal(false);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      const d = await this.kiosco.miKiosco();
      this.datos.set(d);
      this.alias.set(d.alias ?? d.aliasSugerido);
      this.visible.set(d.visible);
    } catch {
      this.aviso.set('No se pudo cargar. Probá de nuevo.');
    }
  }

  protected valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  protected marcado(evento: Event): boolean {
    return (evento.target as HTMLInputElement).checked;
  }

  protected async guardar(): Promise<void> {
    this.errores.set([]);
    this.aviso.set('');
    if (this.pin() !== this.pin2()) {
      this.errores.set(['Los dos PIN no coinciden.']);
      return;
    }
    this.ocupado.set(true);
    try {
      const errores = await this.kiosco.guardarMiKiosco({
        pin: this.pin() || null,
        alias: this.alias(),
        visible: this.visible(),
      });
      if (errores.length) {
        this.errores.set(
          errores.map((e) => e.replace(/^pin: /, 'PIN: ').replace(/^alias: /, 'Nombre: ')),
        );
      } else {
        this.pin.set('');
        this.pin2.set('');
        this.datos.update((d) => (d ? { ...d, tienePin: true } : d));
        this.aviso.set('Guardado.');
      }
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }
}
