import type { Tema } from '../pagina-publica/pagina.modelos';

/**
 * Del tema de un gimnasio (logo, dos colores y modo) a las variables CSS que usan TODAS las pantallas (ADR-0017).
 *
 * ¿Por qué variables y no una hoja de estilos por gimnasio? Porque con 50 gimnasios habría 50 hojas que mantener.
 * Así hay una sola hoja (styles.scss) que dice "el botón usa --color-principal", y cada gimnasio solo cambia el
 * valor de la variable. Agregar un gimnasio no toca ni una línea de CSS.
 *
 * Todo lo que depende del contraste se calcula acá, no lo elige el gimnasio: sobre el verde lima de DARE el texto
 * del botón sale negro; sobre el azul de Gym Norte, blanco. Nadie tiene que acordarse.
 */

/** Los presets cerrados de fondo (ADR-0017). Agregar uno = una entrada más acá y en el backend. */
export type Modo = 'CLARO' | 'OSCURO';

interface Paleta {
  fondo: string;
  superficie: string;
  superficieSuave: string;
  texto: string;
  textoSuave: string;
  borde: string;
  error: string;
  ok: string;
  alerta: string;
}

const PALETAS: Record<Modo, Paleta> = {
  CLARO: {
    fondo: '#F4F5F7',
    superficie: '#FFFFFF',
    superficieSuave: '#F8F9FB',
    texto: '#111827',
    textoSuave: '#5B6170',
    borde: '#E4E7EC',
    error: '#B42318',
    ok: '#067647',
    alerta: '#93370D',
  },
  OSCURO: {
    fondo: '#0A0A0A',
    superficie: '#151515',
    superficieSuave: '#1D1D1D',
    texto: '#F5F5F5',
    textoSuave: '#A3A3A3',
    borde: '#2C2C2C',
    error: '#FDA29B',
    ok: '#75E0A7',
    alerta: '#FEC84B',
  },
};

/** El tema que se usa mientras no llegó el del gimnasio, y en el panel de la plataforma. Neutro a propósito. */
export const TEMA_NEUTRO: Tema = {
  logo: null,
  colorPrincipal: '#344054',
  colorSecundario: '#98A2B3',
  modo: 'CLARO',
};

/** Luminancia relativa de un color #RRGGBB (fórmula de WCAG 2). null si no es un color válido. */
export function luminancia(hex: string): number | null {
  const valor = /^#([0-9a-f]{6})$/i.exec(hex.trim())?.[1];
  if (!valor) {
    return null;
  }
  const [r, g, b] = [0, 2, 4].map((i) => {
    const canal = parseInt(valor.slice(i, i + 2), 16) / 255;
    return canal <= 0.03928 ? canal / 12.92 : ((canal + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/**
 * Contraste entre dos colores, de 1 (iguales) a 21 (negro sobre blanco). WCAG pide 4.5 para texto normal y 3 para
 * texto grande o para distinguir un botón de su fondo.
 */
export function contraste(a: string, b: string): number {
  const la = luminancia(a);
  const lb = luminancia(b);
  if (la === null || lb === null) {
    return 1;
  }
  const [claro, oscuro] = la > lb ? [la, lb] : [lb, la];
  return (claro + 0.05) / (oscuro + 0.05);
}

/** Negro o blanco: el que más contraste tenga sobre ese color. */
export function textoSobreColor(fondo: string): string {
  return contraste(fondo, '#111111') >= contraste(fondo, '#FFFFFF') ? '#111111' : '#FFFFFF';
}

export function modoDe(tema: Pick<Tema, 'modo'>): Modo {
  return tema.modo === 'OSCURO' ? 'OSCURO' : 'CLARO';
}

/**
 * Las variables CSS del tema. Los nombres son el "contrato" con styles.scss: si se cambia uno acá, se cambia allá.
 */
export function variablesDelTema(tema: Tema): Record<string, string> {
  const paleta = PALETAS[modoDe(tema)];
  const principal = valido(tema.colorPrincipal) ?? TEMA_NEUTRO.colorPrincipal;
  const secundario = valido(tema.colorSecundario) ?? TEMA_NEUTRO.colorSecundario;
  return {
    '--color-principal': principal,
    '--texto-sobre-principal': textoSobreColor(principal),
    '--color-secundario': secundario,
    '--texto-sobre-secundario': textoSobreColor(secundario),
    // Enlaces y títulos con color: el principal solo si se lee sobre la tarjeta. El lima sobre blanco no se lee
    // (contraste 1,3): ahí se usa el color de texto y el principal queda para botones y detalles.
    '--color-enlace': contraste(principal, paleta.superficie) >= 4.5 ? principal : paleta.texto,
    '--color-titulo': contraste(principal, paleta.fondo) >= 3 ? principal : paleta.texto,
    '--fondo': paleta.fondo,
    '--superficie': paleta.superficie,
    '--superficie-suave': paleta.superficieSuave,
    '--texto': paleta.texto,
    '--texto-suave': paleta.textoSuave,
    '--borde': paleta.borde,
    '--color-error': paleta.error,
    '--color-ok': paleta.ok,
    '--color-alerta': paleta.alerta,
  };
}

/**
 * Avisos para el que elige los colores en el editor (solo avisa: no impide guardar, porque el gimnasio puede
 * querer su color de marca igual). Sirven para que no se publique un botón que casi no se ve.
 */
export function avisosDeContraste(tema: Tema): string[] {
  const paleta = PALETAS[modoDe(tema)];
  const avisos: string[] = [];
  const conFondo = contraste(tema.colorPrincipal, paleta.superficie);
  if (conFondo < 1.6) {
    avisos.push(
      `El color principal casi no se distingue del fondo (contraste ${conFondo.toFixed(1)}:1). ` +
        (modoDe(tema) === 'CLARO'
          ? 'Probá el modo oscuro o un color más intenso.'
          : 'Probá el modo claro o un color más luminoso.'),
    );
  }
  return avisos;
}

function valido(hex: string | null | undefined): string | null {
  return hex && luminancia(hex) !== null ? hex.toUpperCase() : null;
}
