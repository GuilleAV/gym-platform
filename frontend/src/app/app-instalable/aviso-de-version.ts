import { Component, DestroyRef, InjectionToken, inject, signal } from '@angular/core';
import { DOCUMENT } from '@angular/common';
import { SwUpdate } from '@angular/service-worker';

/** Recarga la página (un token para que los tests lo reemplacen: el navegador de prueba no deja recargar). */
export const RECARGAR = new InjectionToken<() => void>('RECARGAR', {
  providedIn: 'root',
  factory: () => {
    const documento = inject(DOCUMENT);
    return () => documento.location.reload();
  },
});

/**
 * "Hay una versión nueva": el service worker baja la versión nueva en segundo plano y avisa (ADR-0015). Sin este
 * aviso, quien tiene la app abierta seguiría con la vieja hasta cerrarla del todo.
 */
@Component({
  selector: 'app-aviso-de-version',
  styles: `
    .aviso {
      position: fixed;
      left: 1rem;
      right: 1rem;
      bottom: 1rem;
      max-width: 32rem;
      margin: 0 auto;
      display: flex;
      gap: 0.75rem;
      align-items: center;
      justify-content: space-between;
      padding: 0.75rem 1rem;
      border-radius: 10px;
      background: #111827;
      color: #fff;
      z-index: 10;
    }
  `,
  template: `
    @if (hayVersionNueva()) {
      <div class="aviso" role="status">
        <span>Hay una versión nueva de la app.</span>
        <button type="button" (click)="actualizar()">Actualizar</button>
      </div>
    }
  `,
})
export class AvisoDeVersion {
  private readonly recargar = inject(RECARGAR);
  protected readonly hayVersionNueva = signal(false);

  constructor() {
    // Opcional: los tests de otras pantallas no configuran el service worker. isEnabled es false en desarrollo, en
    // el servidor (SSR) y en navegadores sin service worker.
    const actualizaciones = inject(SwUpdate, { optional: true });
    if (!actualizaciones?.isEnabled) return;
    const suscripcion = actualizaciones.versionUpdates.subscribe((evento) => {
      if (evento.type === 'VERSION_READY') this.hayVersionNueva.set(true);
    });
    inject(DestroyRef).onDestroy(() => suscripcion.unsubscribe());
  }

  protected actualizar(): void {
    this.recargar();
  }
}
