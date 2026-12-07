import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { InstalarApp } from '../app-instalable/instalar-app';
import { MiEntrenamientoService, MiHoy } from '../entrenamiento/mi-entrenamiento.service';
import { menuPara, rolPrincipal } from '../marco/menu';
import { musculosDe } from '../marco/musculos';
import { PasoClave } from '../sesion/paso-clave';
import { PasoOlvide } from '../sesion/paso-olvide';
import { PasoRestablecer } from '../sesion/paso-restablecer';
import { SesionService } from '../sesion/sesion.service';
import { Icono } from '../ui/icono';
import { MapaMuscular } from '../ui/mapa-muscular';

/**
 * En qué paso está el usuario (ADR-0008): ingresar con contraseña, o recuperar la contraseña
 * (correo → código + contraseña nueva).
 */
type Paso = 'clave' | 'olvide' | 'restablecer';

/**
 * Página de inicio (/ingresar): el ingreso y, ya adentro, el inicio según el rol (ADR-0017).
 *
 * Cada persona ve primero lo que tiene que hacer: el alumno, su entrenamiento de hoy con el mapa de lo que trabaja;
 * la recepción, un botón directo al mostrador; todos, tarjetas con sus accesos. Las tarjetas salen de la MISMA lista
 * que el menú (menuPara): nunca se desincronizan.
 */
@Component({
  selector: 'app-pagina-inicio',
  imports: [RouterLink, PasoClave, PasoOlvide, PasoRestablecer, InstalarApp, Icono, MapaMuscular],
  styles: `
    :host {
      display: block;
    }
    .saludo {
      display: flex;
      flex-wrap: wrap;
      align-items: end;
      justify-content: space-between;
      gap: 1rem;
      margin-bottom: 1.5rem;
    }
    .fecha {
      margin: 0;
      color: var(--texto-suave);
      font-size: 0.85rem;
      font-weight: 600;
      letter-spacing: 0.06em;
      text-transform: uppercase;
    }
    h1 {
      margin: 0.15rem 0;
      font-size: clamp(2rem, 6vw, 2.8rem);
      text-transform: uppercase;
    }
    h1 .acento {
      color: var(--color-titulo);
    }
    .boton-grande {
      display: inline-flex;
      align-items: center;
      gap: 0.5rem;
      min-height: 3rem;
      padding: 0.75rem 1.4rem;
      border-radius: 999px;
      background: var(--color-principal);
      color: var(--texto-sobre-principal);
      font-weight: 700;
      text-decoration: none;
      box-shadow: var(--sombra);
      transition: filter var(--transicion);
    }
    .boton-grande:hover {
      filter: brightness(1.06);
    }
    .hoy {
      display: grid;
      gap: 1.25rem;
      align-items: center;
      margin: 0 0 2rem;
      padding: clamp(1.25rem, 3vw, 2rem);
      border: 1px solid var(--borde);
      border-radius: calc(var(--radio) * 1.5);
      background:
        radial-gradient(
          90% 120% at 100% 0%,
          color-mix(in srgb, var(--color-principal) 16%, transparent),
          transparent 60%
        ),
        var(--superficie);
      box-shadow: var(--sombra);
    }
    @media (min-width: 44rem) {
      .hoy.con-mapa {
        grid-template-columns: 1fr minmax(14rem, 20rem);
      }
    }
    .hoy h2 {
      margin: 0;
      font-size: clamp(1.6rem, 4vw, 2.2rem);
      text-transform: uppercase;
    }
    .hoy p {
      margin: 0.35rem 0 1rem;
    }
    .etiqueta-chica {
      display: inline-block;
      margin-bottom: 0.4rem;
      color: var(--texto-suave);
      font-size: 0.75rem;
      font-weight: 700;
      letter-spacing: 0.08em;
      text-transform: uppercase;
    }
    .grupo h2 {
      margin: 2rem 0 0.75rem;
      color: var(--texto-suave);
      font-family: var(--fuente-texto);
      font-size: 0.8rem;
      font-weight: 700;
      letter-spacing: 0.08em;
      text-transform: uppercase;
    }
    .accesos {
      display: grid;
      gap: 0.75rem;
      grid-template-columns: repeat(auto-fill, minmax(15rem, 1fr));
    }
    .acceso {
      display: flex;
      align-items: center;
      gap: 0.9rem;
      min-height: 4.5rem;
      padding: 1rem;
      border: 1px solid var(--borde);
      border-radius: var(--radio);
      background: var(--superficie);
      color: var(--texto);
      text-decoration: none;
      box-shadow: var(--sombra);
      transition:
        transform var(--transicion),
        border-color var(--transicion);
    }
    .acceso:hover {
      transform: translateY(-2px);
      border-color: var(--color-principal);
    }
    .acceso .icono-caja {
      display: grid;
      flex: none;
      place-items: center;
      width: 2.75rem;
      height: 2.75rem;
      border-radius: var(--radio-chico);
      background: color-mix(in srgb, var(--color-principal) 15%, var(--superficie));
      color: var(--color-titulo);
      --tam-icono: 1.4rem;
    }
    .acceso .textos {
      display: flex;
      flex: 1;
      flex-direction: column;
      min-width: 0;
    }
    .acceso small {
      color: var(--texto-suave);
    }
    .acceso .flecha {
      color: var(--texto-suave);
    }
    .ingreso-titulo {
      margin: 0 0 0.25rem;
      font-size: 2rem;
      text-transform: uppercase;
    }
  `,
  template: `
    @if (sesion.usuario(); as usuario) {
      <header class="saludo">
        <div>
          <p class="fecha">{{ hoyTexto() }}</p>
          <h1>
            Hola, <span class="acento">{{ primerNombre() }}</span>
          </h1>
          <p class="secundario">{{ rol() }} · {{ usuario.email }}</p>
        </div>
        @if (sesion.esPersonal()) {
          <a routerLink="/recepcion" class="boton-grande"
            ><app-icono nombre="recepcion" /> Ir a recepción</a
          >
        }
      </header>

      @if (sesion.entrena()) {
        <app-instalar-app />
        <section class="hoy" [class.con-mapa]="tieneMusculos()" aria-labelledby="titulo-hoy">
          <div>
            <span class="etiqueta-chica">Tu entrenamiento</span>
            @if (cargandoHoy()) {
              <span class="esqueleto titulo"></span>
              <span class="esqueleto" style="margin-top: 0.75rem"></span>
            } @else if (miHoy()?.sesionEnCurso; as enCurso) {
              <h2 id="titulo-hoy">Tenés un entrenamiento en curso</h2>
              <p class="secundario">Seguí donde lo dejaste: lo que anotaste quedó guardado.</p>
              <a [routerLink]="['/entrenar/sesion', enCurso]" class="boton-grande"
                ><app-icono nombre="entrenar" /> Seguir entrenando</a
              >
            } @else if (rutina(); as r) {
              <h2 id="titulo-hoy">{{ r.nombre }}</h2>
              <p class="secundario">
                {{ r.objetivo || 'Tu rutina' }} · {{ dias().length }}
                {{ dias().length === 1 ? 'día' : 'días' }}
              </p>
              <a routerLink="/entrenar" class="boton-grande"
                ><app-icono nombre="entrenar" /> Entrenar</a
              >
            } @else {
              <h2 id="titulo-hoy">Todavía no tenés rutina</h2>
              <p class="secundario">
                Cuando tu profe te la arme, la vas a ver acá con el mapa de lo que trabajás.
              </p>
            }
          </div>
          @if (tieneMusculos()) {
            <app-mapa-muscular
              [principales]="musculos().principales"
              [secundarios]="musculos().secundarios"
            />
          }
        </section>
      }

      @for (grupo of grupos(); track grupo.titulo) {
        <section class="grupo">
          <h2>{{ grupo.titulo }}</h2>
          <div class="accesos">
            @for (op of grupo.opciones; track op.ruta) {
              <a [routerLink]="op.ruta" class="acceso">
                <span class="icono-caja"><app-icono [nombre]="op.icono" /></span>
                <span class="textos">
                  <strong>{{ op.texto }}</strong>
                  <small>{{ op.detalle }}</small>
                </span>
                <app-icono nombre="flecha" class="flecha" />
              </a>
            }
          </div>
        </section>
      }
    } @else {
      @switch (paso()) {
        @case ('olvide') {
          <app-paso-olvide
            [emailInicial]="email()"
            (codigoEnviado)="irA('restablecer', $event)"
            (volver)="irA('clave', $event)"
          />
        }
        @case ('restablecer') {
          <app-paso-restablecer [email]="email()" (volver)="irA('clave')" />
        }
        @default {
          <app-paso-clave [emailInicial]="email()" (olvide)="irA('olvide', $event)" />
        }
      }
    }
  `,
})
export class PaginaInicio {
  protected readonly sesion = inject(SesionService);
  private readonly entrenamiento = inject(MiEntrenamientoService);
  protected readonly paso = signal<Paso>('clave');
  /** El correo viaja entre pasos para no tener que escribirlo dos veces. */
  protected readonly email = signal('');

  protected readonly miHoy = signal<MiHoy | null>(null);
  protected readonly cargandoHoy = signal(false);
  private readonly roles = computed(() => this.sesion.usuario()?.roles ?? []);
  protected readonly grupos = computed(() => menuPara(this.roles()));
  protected readonly rol = computed(() => rolPrincipal(this.roles()));
  protected readonly primerNombre = computed(
    () => (this.sesion.usuario()?.nombre ?? '').split(/\s+/)[0] ?? '',
  );
  protected readonly rutina = computed(
    () => this.miHoy()?.rutinas.find((r) => r.publicada) ?? null,
  );
  protected readonly dias = computed(() => this.rutina()?.publicada?.dias ?? []);
  protected readonly musculos = computed(() => musculosDe(this.dias()));
  protected readonly tieneMusculos = computed(
    () =>
      !this.miHoy()?.sesionEnCurso &&
      this.musculos().principales.length + this.musculos().secundarios.length > 0,
  );
  /** "Lunes 7 de diciembre", en la zona horaria del gimnasio (no la de la compu). */
  protected readonly hoyTexto = computed(() => fechaDeHoy(this.sesion.gimnasio()?.zonaHoraria));

  constructor() {
    // Si es alumno, trae su entrenamiento de hoy (una vez por ingreso).
    effect(() => {
      if (this.sesion.entrena()) {
        untracked(() => void this.cargarHoy());
      } else {
        untracked(() => this.miHoy.set(null));
      }
    });
  }

  protected irA(paso: Paso, email?: string): void {
    if (email !== undefined) {
      this.email.set(email);
    }
    this.paso.set(paso);
  }

  private async cargarHoy(): Promise<void> {
    this.cargandoHoy.set(true);
    try {
      this.miHoy.set(await this.entrenamiento.hoy());
    } catch {
      this.miHoy.set(null); // sin conexión: se muestra el inicio igual, sin la tarjeta de hoy
    } finally {
      this.cargandoHoy.set(false);
    }
  }
}

function fechaDeHoy(zona: string | undefined): string {
  try {
    const texto = new Intl.DateTimeFormat('es-AR', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      timeZone: zona || undefined,
    }).format(new Date());
    return texto.charAt(0).toUpperCase() + texto.slice(1);
  } catch {
    return ''; // zona horaria desconocida: mejor sin fecha que con una equivocada
  }
}
