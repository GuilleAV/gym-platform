import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { EditorFichaProfesor } from './editor-ficha';
import { DatosProfesor, FichaProfesor, ProfesoresService } from './profesores.service';

/** /mi-perfil: el profesor edita su propia ficha (ADR-0013). El backend la saca de la sesión, no de la URL. */
@Component({
  selector: 'app-pagina-mi-perfil',
  imports: [RouterLink, EditorFichaProfesor],
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>
    <section class="tarjeta">
      <h2>Mi perfil de profesor</h2>
      @if (ficha(); as f) {
        <p class="secundario">{{ f.nombre }} · {{ f.email }}</p>
        <app-editor-ficha-profesor
          [ficha]="f"
          [errores]="errores()"
          [ocupado]="ocupado()"
          (guardar)="guardar($event)"
        />
        <p class="secundario">
          {{
            f.visibleEnWeb
              ? 'Aparecés en la página web del gimnasio.'
              : 'No aparecés en la página web (lo decide la administración).'
          }}
        </p>
      }
      @if (aviso()) {
        <p role="status">{{ aviso() }}</p>
      }
    </section>
  `,
})
export class PaginaMiPerfil implements OnInit {
  private readonly servicio = inject(ProfesoresService);
  protected readonly ficha = signal<FichaProfesor | null>(null);
  protected readonly errores = signal<string[]>([]);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      this.ficha.set(await this.servicio.miFicha());
    } catch {
      this.aviso.set('No se pudo cargar tu perfil.');
    }
  }

  protected async guardar(datos: DatosProfesor): Promise<void> {
    this.ocupado.set(true);
    this.errores.set([]);
    try {
      const r = await this.servicio.guardarMiFicha(datos);
      if (r.tipo === 'ok') {
        this.aviso.set('Perfil guardado.');
        this.ficha.set(await this.servicio.miFicha());
      } else if (r.tipo === 'errores') {
        this.errores.set(r.errores);
      } else {
        this.aviso.set('No se pudo guardar.');
      }
    } catch {
      this.aviso.set('No se pudo conectar con el servidor. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }
}
