import { Component, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MiEntrenamientoService } from './mi-entrenamiento.service';
import { PantallaSesion } from './sesion-entrenamiento';

/**
 * /entrenar/sesion/:id: el alumno entrena desde su celular. La pantalla en sí es {@link PantallaSesion}, la
 * misma que usa el kiosco; acá solo se le dice de dónde leer (la sesión del alumno) y adónde ir al terminar.
 */
@Component({
  selector: 'app-pagina-sesion',
  imports: [RouterLink, PantallaSesion],
  template: `
    <p><a routerLink="/entrenar" class="volver">Mi rutina</a></p>
    <app-sesion-entrenamiento [fuente]="servicio" [sesionId]="id" (terminada)="alTerminar()" />
  `,
})
export class PaginaSesion {
  protected readonly servicio = inject(MiEntrenamientoService);
  private readonly router = inject(Router);
  protected readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  protected alTerminar(): void {
    void this.router.navigate(['/progreso']);
  }
}
