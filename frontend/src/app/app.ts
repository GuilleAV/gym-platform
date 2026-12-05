import { Component, OnInit, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { PaginaPanel } from './panel/pagina-panel';
import { SesionService } from './sesion/sesion.service';

export { textoDeEspera } from './sesion/texto-de-espera';

/**
 * El marco de la app: nombre y bienvenida del gimnasio y, debajo, la página de la ruta actual.
 * Es la misma app para todos los gimnasios: el contenido depende del dominio. En el dominio del panel de la
 * plataforma (admin.localhost) muestra el panel del superadmin.
 *
 * La página pública (/) va a lo ancho y con su propio encabezado; el resto de las pantallas, en la columna angosta
 * con el nombre del gimnasio arriba.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, PaginaPanel],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App implements OnInit {
  protected readonly sesion = inject(SesionService);
  private readonly router = inject(Router);

  /** ¿Estamos en la página pública? (la ruta "/", con o sin #ancla) */
  protected readonly enLaPaginaPublica = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map((e) => e.urlAfterRedirects.split('#')[0].split('?')[0] === '/'),
    ),
    { initialValue: false },
  );

  ngOnInit(): void {
    void this.sesion.iniciar();
  }
}
