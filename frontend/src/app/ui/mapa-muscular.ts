import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

/**
 * El mapa muscular (ADR-0017): un cuerpo de frente y de espalda, dibujado por nosotros en SVG, con los 20 músculos de
 * la tabla `musculo` (V13). Los principales se pintan fuerte con el color del gimnasio; los secundarios, suave.
 *
 * ¿Por qué SVG propio y no una imagen? Pesa pocos KB, se ve nítido en cualquier pantalla, toma el color del tema
 * (en DARE, lima; en Gym Norte, azul) y no depende de dibujos con derechos de terceros. Cada zona lleva el código
 * del músculo: agregar un músculo nuevo es agregar una forma en esta lista.
 *
 * Además del dibujo, el mapa dice en texto qué músculos trabaja (aria-label y leyenda): quien usa lector de pantalla,
 * o no distingue bien los colores, recibe la misma información.
 */

type Forma =
  | { e: [cx: number, cy: number, rx: number, ry: number] }
  | { d: string }
  | { r: [x: number, y: number, ancho: number, alto: number] };

interface Zona {
  codigo: string;
  vista: 'frente' | 'espalda';
  forma: Forma;
  /** true = se dibuja también espejada (lado derecho). Las coordenadas son del lado izquierdo del dibujo. */
  par: boolean;
}

/** Todo se dibuja como <path>: una sola etiqueta en el template, sea elipse, rectángulo o forma libre. */
function trazo(f: Forma): string {
  if ('e' in f) {
    const [cx, cy, rx, ry] = f.e;
    return `M${cx - rx} ${cy}a${rx} ${ry} 0 1 0 ${2 * rx} 0a${rx} ${ry} 0 1 0 ${-2 * rx} 0Z`;
  }
  if ('r' in f) {
    const [x, y, w, h] = f.r;
    const r = 3;
    return (
      `M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}` +
      `h${-(w - 2 * r)}a${r} ${r} 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a${r} ${r} 0 0 1 ${r} ${-r}Z`
    );
  }
  return f.d;
}

/** Los nombres de los 20 músculos (los mismos de la base), para la leyenda cuando no llegan del servidor. */
export const NOMBRES_MUSCULOS: Record<string, string> = {
  PECTORAL: 'Pectoral',
  DORSAL: 'Dorsal ancho',
  TRAPECIO: 'Trapecio',
  ROMBOIDES: 'Romboides',
  LUMBARES: 'Lumbares',
  DELTOIDES_ANTERIOR: 'Deltoides anterior',
  DELTOIDES_LATERAL: 'Deltoides lateral',
  DELTOIDES_POSTERIOR: 'Deltoides posterior',
  BICEPS: 'Bíceps',
  TRICEPS: 'Tríceps',
  ANTEBRAZO: 'Antebrazo',
  ABDOMINALES: 'Abdominales',
  OBLICUOS: 'Oblicuos',
  GLUTEOS: 'Glúteos',
  CUADRICEPS: 'Cuádriceps',
  ISQUIOTIBIALES: 'Isquiotibiales',
  ADUCTORES: 'Aductores',
  ABDUCTORES: 'Abductores',
  GEMELOS: 'Gemelos',
  CARDIOVASCULAR: 'Sistema cardiovascular',
};

const ZONAS: Zona[] = [
  // ---------------------------------------------------------------- frente
  { codigo: 'TRAPECIO', vista: 'frente', par: true, forma: { d: 'M94 60 L74 72 Q86 72 95 70 Z' } },
  {
    codigo: 'PECTORAL',
    vista: 'frente',
    par: true,
    forma: { d: 'M98 76 Q80 73 70 84 Q66 99 75 108 Q89 114 98 108 Z' },
  },
  { codigo: 'DELTOIDES_ANTERIOR', vista: 'frente', par: true, forma: { e: [63, 86, 9, 13] } },
  { codigo: 'DELTOIDES_LATERAL', vista: 'frente', par: true, forma: { e: [53, 90, 5, 11] } },
  { codigo: 'BICEPS', vista: 'frente', par: true, forma: { e: [54, 124, 8, 17] } },
  { codigo: 'ANTEBRAZO', vista: 'frente', par: true, forma: { e: [48, 166, 7, 20] } },
  { codigo: 'ABDOMINALES', vista: 'frente', par: true, forma: { r: [89, 114, 10, 15] } },
  { codigo: 'ABDOMINALES', vista: 'frente', par: true, forma: { r: [89, 132, 10, 15] } },
  { codigo: 'ABDOMINALES', vista: 'frente', par: true, forma: { r: [89, 150, 10, 17] } },
  {
    codigo: 'OBLICUOS',
    vista: 'frente',
    par: true,
    forma: { d: 'M76 116 Q72 141 77 170 L86 172 L87 116 Z' },
  },
  { codigo: 'ABDUCTORES', vista: 'frente', par: true, forma: { e: [70, 207, 5, 12] } },
  { codigo: 'CUADRICEPS', vista: 'frente', par: true, forma: { e: [82, 244, 11, 35] } },
  {
    codigo: 'ADUCTORES',
    vista: 'frente',
    par: true,
    forma: { d: 'M99 213 Q90 221 93 262 Q99 246 99 213 Z' },
  },
  // --------------------------------------------------------------- espalda
  {
    codigo: 'TRAPECIO',
    vista: 'espalda',
    par: false,
    forma: { d: 'M100 56 L72 74 Q86 80 92 96 L100 124 L108 96 Q114 80 128 74 Z' },
  },
  {
    codigo: 'ROMBOIDES',
    vista: 'espalda',
    par: true,
    forma: { d: 'M90 88 L98 94 L98 112 L89 105 Z' },
  },
  { codigo: 'DELTOIDES_POSTERIOR', vista: 'espalda', par: true, forma: { e: [63, 86, 9, 13] } },
  { codigo: 'DELTOIDES_LATERAL', vista: 'espalda', par: true, forma: { e: [53, 90, 5, 11] } },
  {
    codigo: 'DORSAL',
    vista: 'espalda',
    par: true,
    forma: { d: 'M74 98 Q70 128 84 156 L96 146 L96 118 Q86 108 74 98 Z' },
  },
  { codigo: 'TRICEPS', vista: 'espalda', par: true, forma: { e: [54, 124, 8, 17] } },
  { codigo: 'ANTEBRAZO', vista: 'espalda', par: true, forma: { e: [48, 166, 7, 20] } },
  {
    codigo: 'LUMBARES',
    vista: 'espalda',
    par: true,
    forma: { d: 'M90 148 L99 142 L99 178 L90 180 Z' },
  },
  { codigo: 'ABDUCTORES', vista: 'espalda', par: true, forma: { e: [72, 189, 5, 10] } },
  { codigo: 'GLUTEOS', vista: 'espalda', par: true, forma: { e: [87, 200, 13, 14] } },
  { codigo: 'ISQUIOTIBIALES', vista: 'espalda', par: true, forma: { e: [84, 249, 11, 31] } },
  { codigo: 'GEMELOS', vista: 'espalda', par: true, forma: { e: [84, 314, 9, 22] } },
];

/** La silueta (igual de frente y de espalda): formas simples del mismo color que se ven como un solo cuerpo. */
const SILUETA: Forma[] = [
  { e: [100, 32, 17, 21] },
  { r: [92, 50, 16, 16] },
  {
    d: 'M72 66 Q100 58 128 66 L142 76 Q150 84 146 100 L136 120 Q131 150 134 176 Q136 192 130 204 L70 204 Q64 192 66 176 Q69 150 64 120 L54 100 Q50 84 58 76 Z',
  },
  { e: [54, 120, 12, 28] },
  { e: [146, 120, 12, 28] },
  { e: [48, 166, 10, 25] },
  { e: [152, 166, 10, 25] },
  { e: [45, 199, 7, 10] },
  { e: [155, 199, 7, 10] },
  { r: [68, 186, 64, 32] },
  { e: [84, 242, 17, 45] },
  { e: [116, 242, 17, 45] },
  { e: [84, 284, 11, 8] },
  { e: [116, 284, 11, 8] },
  { e: [84, 316, 11, 30] },
  { e: [116, 316, 11, 30] },
  { e: [84, 352, 10, 6] },
  { e: [116, 352, 10, 6] },
];

type Intensidad = 'principal' | 'secundario' | 'nada';

@Component({
  selector: 'app-mapa-muscular',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mapa-muscular', '[class.chico]': 'chico()' },
  styles: `
    :host {
      display: inline-flex;
      flex-direction: column;
      gap: 0.5rem;
      --mm-cuerpo: color-mix(in srgb, var(--texto, #111) 9%, var(--superficie, #fff));
      --mm-musculo: color-mix(in srgb, var(--texto, #111) 17%, var(--superficie, #fff));
      --mm-secundario: color-mix(
        in srgb,
        var(--color-principal, #344054) 42%,
        var(--superficie, #fff)
      );
    }
    svg {
      width: 100%;
      max-width: 22rem;
      height: auto;
    }
    :host(.chico) svg {
      width: 7.5rem;
    }
    .cuerpo {
      fill: var(--mm-cuerpo);
    }
    .zona {
      fill: var(--mm-musculo);
      stroke: var(--superficie, #fff);
      stroke-width: 1.2;
      transition: fill 160ms ease;
    }
    .zona.secundario {
      fill: var(--mm-secundario);
    }
    .zona.principal {
      fill: var(--color-principal, #344054);
    }
    .interactivo .zona {
      cursor: pointer;
    }
    .interactivo .zona:hover {
      stroke: var(--texto, #111);
    }
    .vista {
      fill: var(--texto-suave, #5b6170);
      font: 600 11px var(--fuente-texto, sans-serif);
      text-anchor: middle;
      letter-spacing: 0.08em;
    }
    .corazon {
      fill: var(--mm-musculo);
    }
    .corazon.principal {
      fill: var(--color-principal, #344054);
    }
    .corazon.secundario {
      fill: var(--mm-secundario);
    }
    .leyenda {
      display: flex;
      flex-wrap: wrap;
      gap: 0.35rem;
      margin: 0;
      padding: 0;
      list-style: none;
      font-size: 0.8rem;
    }
    .leyenda li {
      display: inline-flex;
      align-items: center;
      gap: 0.35rem;
      padding: 0.15rem 0.55rem;
      border-radius: 999px;
      background: var(--superficie-suave, #f8f9fb);
      border: 1px solid var(--borde, #e4e7ec);
    }
    .punto {
      width: 0.6rem;
      height: 0.6rem;
      border-radius: 50%;
      background: var(--color-principal, #344054);
    }
    .punto.secundario {
      background: var(--mm-secundario);
    }
  `,
  template: `
    <svg
      viewBox="0 0 410 380"
      role="img"
      [attr.aria-label]="descripcion()"
      [class.interactivo]="interactivo()"
    >
      @for (vista of vistas; track vista.id) {
        <g [attr.transform]="vista.desplazamiento">
          @for (d of silueta; track $index) {
            <path class="cuerpo" [attr.d]="d" />
          }
          @for (z of zonasDe(vista.id); track $index) {
            <path
              [attr.class]="'zona ' + intensidad(z.codigo)"
              [attr.d]="z.d"
              [attr.data-musculo]="z.codigo"
              (click)="tocar(z.codigo)"
            >
              <title>{{ nombre(z.codigo) }}</title>
            </path>
            @if (z.par) {
              <path
                [attr.class]="'zona ' + intensidad(z.codigo)"
                [attr.d]="z.d"
                transform="translate(200 0) scale(-1 1)"
                [attr.data-musculo]="z.codigo"
                (click)="tocar(z.codigo)"
              >
                <title>{{ nombre(z.codigo) }}</title>
              </path>
            }
          }
          <text class="vista" x="100" y="376">{{ vista.texto }}</text>
        </g>
      }
      @if (intensidad('CARDIOVASCULAR') !== 'nada') {
        <path
          [attr.class]="'corazon ' + intensidad('CARDIOVASCULAR')"
          data-musculo="CARDIOVASCULAR"
          d="M217 30 C217 22 207 20 205 27 C203 20 193 22 193 30 C193 38 205 44 205 46 C205 44 217 38 217 30 Z"
        >
          <title>{{ nombre('CARDIOVASCULAR') }}</title>
        </path>
      }
    </svg>
    @if (conLeyenda() && (principales().length || secundarios().length)) {
      <ul class="leyenda">
        @for (m of principales(); track m) {
          <li><span class="punto" aria-hidden="true"></span>{{ nombre(m) }}</li>
        }
        @for (m of soloSecundarios(); track m) {
          <li><span class="punto secundario" aria-hidden="true"></span>{{ nombre(m) }}</li>
        }
      </ul>
    }
  `,
})
export class MapaMuscular {
  /** Códigos de los músculos principales (fuerte). */
  readonly principales = input<readonly string[]>([]);
  /** Códigos de los secundarios (suave). Si un músculo está en las dos listas, gana principal. */
  readonly secundarios = input<readonly string[]>([]);
  /** Nombres que mandó el servidor (si no, los de NOMBRES_MUSCULOS). */
  readonly nombres = input<ReadonlyMap<string, string> | null>(null);
  readonly chico = input(false);
  readonly conLeyenda = input(false);
  /** Si se puede tocar un músculo (por ejemplo, para filtrar ejercicios). */
  readonly interactivo = input(false);
  readonly elegir = output<string>();

  protected readonly silueta = SILUETA.map(trazo);
  protected readonly vistas = [
    { id: 'frente' as const, texto: 'FRENTE', desplazamiento: null },
    { id: 'espalda' as const, texto: 'ESPALDA', desplazamiento: 'translate(210 0)' },
  ];

  private readonly fuertes = computed(() => new Set(this.principales()));
  private readonly suaves = computed(() => new Set(this.secundarios()));
  protected readonly descripcion = computed(() => {
    const p = this.principales().map((m) => this.nombre(m));
    const s = this.secundarios()
      .filter((m) => !this.fuertes().has(m))
      .map((m) => this.nombre(m));
    if (!p.length && !s.length) return 'Mapa muscular sin músculos marcados';
    return [
      p.length ? `Principales: ${p.join(', ')}` : '',
      s.length ? `Secundarios: ${s.join(', ')}` : '',
    ]
      .filter(Boolean)
      .join('. ');
  });

  private readonly zonas = {
    frente: ZONAS.filter((z) => z.vista === 'frente').map((z) => ({ ...z, d: trazo(z.forma) })),
    espalda: ZONAS.filter((z) => z.vista === 'espalda').map((z) => ({ ...z, d: trazo(z.forma) })),
  };
  protected readonly soloSecundarios = computed(() =>
    this.secundarios().filter((m) => !this.fuertes().has(m)),
  );

  protected zonasDe(vista: 'frente' | 'espalda') {
    return this.zonas[vista];
  }

  protected intensidad(codigo: string): Intensidad {
    if (this.fuertes().has(codigo)) return 'principal';
    if (this.suaves().has(codigo)) return 'secundario';
    return 'nada';
  }

  protected nombre(codigo: string): string {
    return this.nombres()?.get(codigo) ?? NOMBRES_MUSCULOS[codigo] ?? codigo;
  }

  protected tocar(codigo: string): void {
    if (this.interactivo()) {
      this.elegir.emit(codigo);
    }
  }
}

/** Todos los códigos que el dibujo sabe pintar (para el test: que no falte ninguno de la base). */
export const CODIGOS_DIBUJADOS = new Set(ZONAS.map((z) => z.codigo).concat('CARDIOVASCULAR'));
