import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** El pie público del gimnasio (ADR-0017): el mismo en la página y en los formularios. */
@Component({
  selector: 'app-pie-publico',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <footer class="pie">
      <span>© {{ nombre() }}</span>
      <span aria-hidden="true">·</span>
      <a routerLink="/inscripcion">Inscribite</a>
      <span aria-hidden="true">·</span>
      <a routerLink="/postulacion">¿Sos profe? Trabajá con nosotros</a>
    </footer>
  `,
})
export class PiePublico {
  readonly nombre = input.required<string>();
}
