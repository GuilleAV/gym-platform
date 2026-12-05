import { Component, OnInit, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { PaginaPanel } from './panel/pagina-panel';
import { SesionService } from './sesion/sesion.service';

export { textoDeEspera } from './sesion/texto-de-espera';

/**
 * El marco de la app: nombre y bienvenida del gimnasio y, debajo, la página de la ruta actual.
 * Es la misma app para todos los gimnasios: el contenido depende del dominio. En el dominio del panel de la
 * plataforma (admin.localhost) muestra el panel del superadmin.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, PaginaPanel],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App implements OnInit {
  protected readonly sesion = inject(SesionService);

  ngOnInit(): void {
    void this.sesion.iniciar();
  }
}
