import { Bloque } from '../pagina-publica/pagina.modelos';

/** El catálogo de bloques (ADR-0009): nombre para mostrar y cómo arranca uno nuevo. */
export const CATALOGO: { tipo: Bloque['tipo']; nombre: string; nuevo: () => Bloque }[] = [
  {
    tipo: 'PORTADA',
    nombre: 'Portada',
    nuevo: () => ({
      tipo: 'PORTADA',
      visible: true,
      titulo: '',
      textoBoton: 'Inscribite',
      fotos: [],
    }),
  },
  {
    tipo: 'QUIENES_SOMOS',
    nombre: 'Quiénes somos',
    nuevo: () => ({ tipo: 'QUIENES_SOMOS', visible: true, texto: '' }),
  },
  {
    tipo: 'ACTIVIDADES',
    nombre: 'Actividades',
    nuevo: () => ({ tipo: 'ACTIVIDADES', visible: true, items: [{ nombre: '' }] }),
  },
  {
    tipo: 'HORARIOS',
    nombre: 'Horarios',
    nuevo: () => ({ tipo: 'HORARIOS', visible: true, filas: [{ dias: '', horario: '' }] }),
  },
  {
    tipo: 'PLANES',
    nombre: 'Planes y precios',
    nuevo: () => ({ tipo: 'PLANES', visible: true, items: [{ nombre: '', precio: '' }] }),
  },
  {
    tipo: 'PROFESORES',
    nombre: 'Profesores',
    nuevo: () => ({ tipo: 'PROFESORES', visible: true, items: [{ nombre: '' }] }),
  },
  {
    tipo: 'GALERIA',
    nombre: 'Galería',
    nuevo: () => ({ tipo: 'GALERIA', visible: true, fotos: [] }),
  },
  { tipo: 'CONTACTO', nombre: 'Contacto', nuevo: () => ({ tipo: 'CONTACTO', visible: true }) },
];

export function nombreDe(tipo: Bloque['tipo']): string {
  return CATALOGO.find((c) => c.tipo === tipo)?.nombre ?? tipo;
}

/**
 * Reparte los errores del backend ("bloques[2].items[0].nombre: obligatorio") por bloque, para mostrar cada uno
 * debajo del bloque que corresponde. Los que no son de un bloque van en "generales" (índice -1).
 */
export function erroresPorBloque(errores: string[]): Map<number, string[]> {
  const mapa = new Map<number, string[]>();
  for (const error of errores) {
    const indice = /^bloques\[(\d+)\]/.exec(error)?.[1];
    const clave = indice === undefined ? -1 : Number(indice);
    const texto = error.replace(/^bloques\[\d+\]\.?/, '');
    mapa.set(clave, [...(mapa.get(clave) ?? []), texto.replace(/^: /, '')]);
  }
  return mapa;
}
