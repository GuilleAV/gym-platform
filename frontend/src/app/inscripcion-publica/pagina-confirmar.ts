import { Location } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { InscripcionPublicaService } from './inscripcion-publica.service';

/**
 * /inscripcion/confirmar#t=… y /postulacion/confirmar#t=…: el enlace del correo (ADR-0010 y ADR-0013). Confirma
 * que el correo es de quien completó el formulario y el pedido pasa a la bandeja. La ruta dice cuál de los dos es
 * (data.tipo).
 */
@Component({
  selector: 'app-pagina-confirmar',
  imports: [RouterLink],
  template: `
    <section class="tarjeta" role="status">
      @switch (estado()) {
        @case ('confirmando') {
          <p class="secundario">Confirmando…</p>
        }
        @case ('confirmada') {
          <h2>¡Listo, correo confirmado!</h2>
          @if (esPostulacion) {
            <p>
              El gimnasio va a revisar tu postulación. Si avanza, te llega un correo para activar tu
              cuenta de profesor.
            </p>
          } @else {
            <p>
              El gimnasio va a revisar tu pedido. Cuando lo apruebe, te llega otro correo para
              completar tu ficha y elegir tu contraseña.
            </p>
          }
        }
        @case ('invalida') {
          <h2>El enlace no sirve</h2>
          <p>Puede que haya vencido (dura 24 horas) o que ya lo hayas usado.</p>
          <p>
            <a [routerLink]="esPostulacion ? '/postulacion' : '/inscripcion'"
              >Volver al formulario</a
            >
          </p>
        }
        @case ('error') {
          <h2>No se pudo confirmar</h2>
          <p>No pudimos conectar con el servidor. Probá abrir el enlace de nuevo en un rato.</p>
        }
      }
    </section>
  `,
})
export class PaginaConfirmar implements OnInit {
  private readonly servicio = inject(InscripcionPublicaService);
  private readonly ruta = inject(ActivatedRoute);
  private readonly ubicacion = inject(Location);
  protected readonly esPostulacion = this.ruta.snapshot.data?.['tipo'] === 'postulacion';
  protected readonly estado = signal<'confirmando' | 'confirmada' | 'invalida' | 'error'>(
    'confirmando',
  );

  async ngOnInit(): Promise<void> {
    // El token viene después del # : el navegador nunca lo manda al servidor (no queda en logs).
    const token = new URLSearchParams(this.ruta.snapshot.fragment ?? '').get('t');
    // Lo borra de la barra y del historial.
    this.ubicacion.replaceState(
      this.esPostulacion ? '/postulacion/confirmar' : '/inscripcion/confirmar',
    );
    if (!token) {
      this.estado.set('invalida');
      return;
    }
    try {
      this.estado.set(
        (await this.servicio.confirmar(token, this.esPostulacion ? 'postulacion' : 'inscripcion'))
          ? 'confirmada'
          : 'invalida',
      );
    } catch {
      this.estado.set('error');
    }
  }
}
