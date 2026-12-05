import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Location } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { SesionService } from '../sesion/sesion.service';

type Estado = 'entrando' | 'invalido' | 'error';

/**
 * /soporte#t=PASE: adonde llega el superadmin después de tocar "Entrar" en el panel (ADR-0003 §2).
 *
 * Canjea el pase de 60 segundos por una sesión en este gimnasio y lo manda al inicio. Igual que en las
 * invitaciones, el pase viene en el fragmento (nunca viaja al servidor en la URL) y se borra de la barra enseguida.
 */
@Component({
  selector: 'app-pagina-soporte',
  template: `
    @switch (estado()) {
      @case ('entrando') {
        <p class="secundario">Entrando como superadmin…</p>
      }
      @case ('invalido') {
        <section class="tarjeta">
          <h2>El pase no es válido o ya venció</h2>
          <p class="secundario">
            Dura 60 segundos y sirve una sola vez. Volvé al panel y tocá "Entrar" de nuevo.
          </p>
        </section>
      }
      @case ('error') {
        <section class="tarjeta">
          <h2>No se pudo conectar con el servidor</h2>
          <p class="secundario">Volvé al panel y probá de nuevo.</p>
        </section>
      }
    }
  `,
})
export class PaginaSoporte implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly ruta = inject(ActivatedRoute);
  private readonly ubicacion = inject(Location);
  private readonly router = inject(Router);
  private readonly sesion = inject(SesionService);

  protected readonly estado = signal<Estado>('entrando');

  async ngOnInit(): Promise<void> {
    const token = new URLSearchParams(this.ruta.snapshot.fragment ?? '').get('t') ?? '';
    this.ubicacion.replaceState('/soporte'); // borra el #t=... de la barra y del historial
    if (!token) {
      this.estado.set('invalido');
      return;
    }
    try {
      await this.sesion.esperarCarga(); // primero el token CSRF de este gimnasio
      await firstValueFrom(this.http.post<void>('/api/soporte/canjear', { token }));
      await this.sesion.alQuedarAdentro();
      await this.router.navigateByUrl('/ingresar');
    } catch (error) {
      this.estado.set(
        error instanceof HttpErrorResponse && error.status === 404 ? 'invalido' : 'error',
      );
    }
  }
}
