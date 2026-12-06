import { Component, DestroyRef, OnInit, PLATFORM_ID, inject, signal } from '@angular/core';
import { isPlatformBrowser } from '@angular/common';

/** El evento que Chrome y Edge (Android y computadora) disparan cuando la app se puede instalar. */
interface PedidoDeInstalacion extends Event {
  prompt(): Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

/**
 * "Instalá la app" (ADR-0015). Android/Chrome: un botón que abre el diálogo del sistema. iPhone/iPad: Safari no
 * tiene ese diálogo, así que se explica cómo hacerlo a mano. Si ya está instalada (abierta como app), no muestra nada.
 */
@Component({
  selector: 'app-instalar-app',
  template: `
    @if (pedido()) {
      <p>
        <button type="button" class="secundaria" (click)="instalar()">
          📲 Instalar la app en este celular
        </button>
      </p>
    } @else if (esIos()) {
      <p class="secundario">
        📲 Para tenerla como app: tocá <strong>Compartir</strong> y después
        <strong>Agregar a inicio</strong>.
      </p>
    }
  `,
})
export class InstalarApp implements OnInit {
  private readonly enNavegador = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly destruir = inject(DestroyRef);
  protected readonly pedido = signal<PedidoDeInstalacion | null>(null);
  protected readonly esIos = signal(false);

  ngOnInit(): void {
    if (!this.enNavegador || window.matchMedia?.('(display-mode: standalone)').matches) return;
    const alPoderInstalar = (evento: Event) => {
      evento.preventDefault(); // que no salga la barrita del navegador: se ofrece con nuestro botón
      this.pedido.set(evento as PedidoDeInstalacion);
    };
    window.addEventListener('beforeinstallprompt', alPoderInstalar);
    this.destruir.onDestroy(() =>
      window.removeEventListener('beforeinstallprompt', alPoderInstalar),
    );
    const agente = navigator.userAgent;
    // iPadOS se presenta como Mac: se reconoce por la pantalla táctil.
    this.esIos.set(
      /iPhone|iPad|iPod/.test(agente) ||
        (agente.includes('Macintosh') && navigator.maxTouchPoints > 1),
    );
  }

  protected async instalar(): Promise<void> {
    const pedido = this.pedido();
    if (!pedido) return;
    await pedido.prompt();
    await pedido.userChoice;
    this.pedido.set(null); // el evento sirve una sola vez
  }
}
