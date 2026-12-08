import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * Íconos propios, dibujados con trazos simples en una grilla de 24×24 (ADR-0017).
 *
 * ¿Por qué no una librería de íconos? Para 20 íconos, una librería suma peso y una dependencia más que actualizar.
 * Un SVG en línea además toma el color del texto (currentColor): en el menú oscuro de DARE sale blanco, en Gym Norte
 * gris oscuro, sin hacer nada.
 */
const TRAZOS = {
  inicio: 'M3 11l9-7 9 7M5 10v10h5v-6h4v6h5V10',
  rutina: 'M9 4h6v3H9zM7 5H5v16h14V5h-2M8 12h8M8 16h5',
  progreso: 'M4 20V10M10 20V4M16 20v-7M22 20H2',
  pin: 'M7 11V8a5 5 0 0110 0v3M5 11h14v10H5zM12 15v2',
  recepcion: 'M4 20h16M6 20v-7h12v7M12 13V9M8 9h8a4 4 0 00-8 0',
  alumnos:
    'M9 11a4 4 0 100-8 4 4 0 000 8zM2 21v-1a6 6 0 0112 0v1M16 3.5a4 4 0 010 7.5M18 14a6 6 0 014 6v1',
  rutinas: 'M9 6h11M9 12h11M9 18h11M4 6h.01M4 12h.01M4 18h.01',
  ejercicios: 'M6 8v8M3 10v4M18 8v8M21 10v4M6 12h12',
  perfil: 'M12 12a4 4 0 100-8 4 4 0 000 8zM4 21v-1a8 8 0 0116 0v1',
  profesores: 'M12 11a4 4 0 100-8 4 4 0 000 8zM5 21v-1a7 7 0 0110.5-6M16 19l2 2 4-4',
  personal: 'M4 5h16v14H4zM9 12a2 2 0 100-4 2 2 0 000 4zM6 16a3 3 0 016 0M14 9h3M14 13h3',
  kiosco: 'M6 3h12v18H6zM10 18h4',
  planes: 'M3 12V3h9l9 9-9 9zM7.5 7.5h.01',
  caja: 'M3 7h18v12H3zM3 11h18M7 15h3',
  cobros: 'M12 3v18M16 7H10a3 3 0 000 6h4a3 3 0 010 6H7',
  pagina: 'M12 21a9 9 0 100-18 9 9 0 000 18zM3 12h18M12 3a14 14 0 010 18M12 3a14 14 0 000 18',
  fotos: 'M3 5h18v14H3zM3 16l5-5 4 4 3-3 6 6M15 9h.01',
  salir: 'M15 4h4v16h-4M10 8l-4 4 4 4M6 12h10',
  menu: 'M4 6h16M4 12h16M4 18h16',
  cerrar: 'M6 6l12 12M18 6L6 18',
  flecha: 'M9 6l6 6-6 6',
  entrenar: 'M8 5v14l11-7z',
  ver: 'M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 15a3 3 0 100-6 3 3 0 000 6z',
} as const;

export type NombreIcono = keyof typeof TRAZOS;

@Component({
  selector: 'app-icono',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'icono', 'aria-hidden': 'true' },
  styles: `
    :host {
      display: inline-flex;
      flex: none;
      width: var(--tam-icono, 1.25rem);
      height: var(--tam-icono, 1.25rem);
    }
    svg {
      width: 100%;
      height: 100%;
    }
  `,
  template: `
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      stroke-width="1.8"
      stroke-linecap="round"
      stroke-linejoin="round"
    >
      <path [attr.d]="trazo()" />
    </svg>
  `,
})
export class Icono {
  readonly nombre = input.required<NombreIcono>();
  protected readonly trazo = computed(() => TRAZOS[this.nombre()]);
}
