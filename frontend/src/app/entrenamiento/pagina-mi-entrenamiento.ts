import { Component, OnInit, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { musculosDe } from '../marco/musculos';
import { MapaMuscular } from '../ui/mapa-muscular';
import { MiEntrenamientoService, MiHoy } from './mi-entrenamiento.service';
import { DiaVista } from './rutinas.service';

/**
 * /entrenar: lo primero que ve el alumno. Sus rutinas publicadas, con los días; toca uno y empieza (ADR-0012 §4).
 * Pensada para el celular: botones grandes, una columna.
 */
@Component({
  selector: 'app-pagina-mi-entrenamiento',
  imports: [RouterLink, MapaMuscular],
  styles: `
    .dia {
      display: grid;
      grid-template-columns: auto 1fr auto;
      align-items: center;
      gap: 0.9rem;
      padding: 0.85rem 0;
      border-bottom: 1px solid var(--borde);
    }
    .dia:last-child {
      border-bottom: 0;
    }
    .dia h3 {
      margin: 0;
      text-transform: uppercase;
    }
    @media (max-width: 30rem) {
      .dia {
        grid-template-columns: auto 1fr;
      }
      .dia button {
        grid-column: 1 / -1;
      }
    }
  `,
  template: `
    <p><a routerLink="/ingresar" class="volver">Volver al inicio</a></p>

    @if (hoy(); as h) {
      @if (h.sesionEnCurso) {
        <section class="tarjeta">
          <p><strong>Tenés un entrenamiento sin terminar.</strong></p>
          <a [routerLink]="['/entrenar/sesion', h.sesionEnCurso]">Seguir entrenando</a>
        </section>
      }
      @for (r of h.rutinas; track r.id) {
        <section class="tarjeta">
          <h2>{{ r.nombre }}</h2>
          @if (r.objetivo) {
            <p class="secundario">{{ r.objetivo }}</p>
          }
          @for (d of r.publicada?.dias ?? []; track d.id) {
            <div class="dia">
              <app-mapa-muscular
                [chico]="true"
                [principales]="musculos(d).principales"
                [secundarios]="musculos(d).secundarios"
              />
              <div>
                <h3>{{ d.nombre }}</h3>
                <div class="secundario">{{ d.ejercicios.length }} ejercicios</div>
              </div>
              <button type="button" [disabled]="ocupado()" (click)="empezar(d.id)">Empezar</button>
            </div>
          }
        </section>
      } @empty {
        <section class="tarjeta">
          <p>Todavía no tenés una rutina publicada. Pedísela a tu profesor.</p>
        </section>
      }
      <p><a routerLink="/progreso">Ver mi progreso</a></p>
    }
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
  `,
})
export class PaginaMiEntrenamiento implements OnInit {
  private readonly servicio = inject(MiEntrenamientoService);
  private readonly router = inject(Router);

  protected readonly hoy = signal<MiHoy | null>(null);
  protected readonly aviso = signal('');
  protected readonly ocupado = signal(false);
  protected readonly musculos = (dia: DiaVista) => musculosDe([dia]);

  async ngOnInit(): Promise<void> {
    try {
      this.hoy.set(await this.servicio.hoy());
    } catch {
      this.aviso.set('No se pudo cargar tu rutina. Probá de nuevo.');
    }
  }

  protected async empezar(diaId: number): Promise<void> {
    this.ocupado.set(true);
    try {
      const id = await this.servicio.empezar(diaId);
      await this.router.navigate(['/entrenar/sesion', id]);
    } catch {
      this.aviso.set('No se pudo empezar. Probá de nuevo.');
    } finally {
      this.ocupado.set(false);
    }
  }
}
