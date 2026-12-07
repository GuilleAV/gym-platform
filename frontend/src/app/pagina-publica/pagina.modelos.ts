/**
 * La página pública (ADR-0009), tal como la manda GET /api/pagina. Los bloques son un catálogo cerrado: el campo
 * "tipo" dice cuál es. Agregar un bloque nuevo = un tipo más acá y su componente en bloques/.
 */
export interface Tema {
  /** Id de una foto de la galería, o null. */
  logo: string | null;
  colorPrincipal: string;
  colorSecundario: string;
  /** Fondo claro u oscuro (ADR-0017). Opcional: un backend viejo no lo manda, y entonces es CLARO. */
  modo?: 'CLARO' | 'OSCURO';
}

export interface Portada {
  tipo: 'PORTADA';
  visible: boolean;
  titulo: string;
  frase?: string | null;
  textoBoton?: string | null;
  fotos: string[];
  /** Cómo pasan las fotos (ADR-0017). Si no vienen: automático, fundido, normal. */
  movimiento?: 'AUTOMATICO' | 'MANUAL';
  efecto?: 'FUNDIDO' | 'DESLIZAR';
  velocidad?: 'LENTA' | 'NORMAL' | 'RAPIDA';
}

export interface QuienesSomos {
  tipo: 'QUIENES_SOMOS';
  visible: boolean;
  titulo?: string | null;
  texto: string;
  foto?: string | null;
}

export interface Actividades {
  tipo: 'ACTIVIDADES';
  visible: boolean;
  titulo?: string | null;
  items: { nombre: string; descripcion?: string | null; foto?: string | null }[];
}

export interface Horarios {
  tipo: 'HORARIOS';
  visible: boolean;
  titulo?: string | null;
  filas: { dias: string; horario: string }[];
}

export interface Planes {
  tipo: 'PLANES';
  visible: boolean;
  titulo?: string | null;
  items: { nombre: string; precio: string; incluye?: string | null }[];
}

export interface Profesores {
  tipo: 'PROFESORES';
  visible: boolean;
  titulo?: string | null;
  items: { nombre: string; especialidad?: string | null; foto?: string | null }[];
}

export interface Galeria {
  tipo: 'GALERIA';
  visible: boolean;
  titulo?: string | null;
  fotos: string[];
}

export interface Contacto {
  tipo: 'CONTACTO';
  visible: boolean;
  titulo?: string | null;
  direccion?: string | null;
  whatsapp?: string | null;
  instagram?: string | null;
  horarioAtencion?: string | null;
}

export type Bloque =
  Portada | QuienesSomos | Actividades | Horarios | Planes | Profesores | Galeria | Contacto;

export interface PaginaPublica {
  gimnasio: string;
  tema: Tema;
  bloques: Bloque[];
  /** false = el gimnasio todavía no publicó nada: se muestra una portada mínima. */
  publicada: boolean;
}

/** La dirección de una versión de una foto (ADR-0004). */
export function urlFoto(id: string, variante: '320' | '800' | '1600' = '800'): string {
  return `/api/media/${id}/${variante}`;
}

/**
 * Para srcset: el navegador elige la versión según el ancho de la pantalla. Un celular baja la de 800 px, una
 * pantalla grande la de 1600: nadie descarga más de lo que necesita.
 */
export function srcsetFoto(id: string): string {
  return `${urlFoto(id, '320')} 320w, ${urlFoto(id, '800')} 800w, ${urlFoto(id, '1600')} 1600w`;
}

/**
 * Blanco o negro, lo que se lea mejor sobre ese color (luminancia relativa, como pide WCAG). Así, aunque el
 * superadmin elija un amarillo claro, el texto del botón se sigue leyendo.
 */
export function textoSobre(hex: string): string {
  const valor = /^#([0-9a-f]{6})$/i.exec(hex)?.[1];
  if (!valor) {
    return '#ffffff';
  }
  const [r, g, b] = [0, 2, 4].map((i) => {
    const canal = parseInt(valor.slice(i, i + 2), 16) / 255;
    return canal <= 0.03928 ? canal / 12.92 : ((canal + 0.055) / 1.055) ** 2.4;
  });
  const luminancia = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  return luminancia > 0.4 ? '#111827' : '#ffffff';
}
