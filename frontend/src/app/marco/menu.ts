import type { NombreIcono } from '../ui/icono';

/**
 * El menú de la app según los roles (ADR-0017). Es una función pura: recibe roles, devuelve opciones. Así se testea
 * sola, y la misma lista arma el menú lateral (compu), el menú desplegable (celular) y las tarjetas del inicio.
 *
 * Esconder una opción es solo comodidad: la seguridad real la decide el backend en cada pedido (y los guards de las
 * rutas). Un alumno que escribe /recepcion a mano igual recibe un "no".
 */
export interface OpcionMenu {
  ruta: string;
  texto: string;
  icono: NombreIcono;
  /** Una línea para las tarjetas del inicio. */
  detalle: string;
}

export interface GrupoMenu {
  titulo: string;
  opciones: OpcionMenu[];
}

const ALUMNO: OpcionMenu[] = [
  {
    ruta: '/entrenar',
    texto: 'Mi rutina',
    icono: 'rutina',
    detalle: 'Tu plan y el entrenamiento de hoy',
  },
  {
    ruta: '/progreso',
    texto: 'Mi progreso',
    icono: 'progreso',
    detalle: 'Cómo vienen tus pesos y series',
  },
  {
    ruta: '/mi-kiosco',
    texto: 'Mi PIN del kiosco',
    icono: 'pin',
    detalle: 'Para entrar con la tablet',
  },
];

const MOSTRADOR: OpcionMenu[] = [
  {
    ruta: '/recepcion',
    texto: 'Recepción',
    icono: 'recepcion',
    detalle: 'Inscripciones y solicitudes de la web',
  },
  {
    ruta: '/alumnos',
    texto: 'Alumnos',
    icono: 'alumnos',
    detalle: 'Buscar, ver fichas, cobrar y revisar pendientes',
  },
  { ruta: '/caja', texto: 'Caja', icono: 'caja', detalle: 'Abrir, ver y cerrar tu turno' },
];

const ENTRENAMIENTO: OpcionMenu[] = [
  { ruta: '/rutinas', texto: 'Rutinas', icono: 'rutinas', detalle: 'Armar y publicar rutinas' },
  {
    ruta: '/ejercicios',
    texto: 'Ejercicios',
    icono: 'ejercicios',
    detalle: 'El catálogo, con sus músculos',
  },
];

const MI_PERFIL: OpcionMenu = {
  ruta: '/mi-perfil',
  texto: 'Mi perfil',
  icono: 'perfil',
  detalle: 'Tu ficha de profesor',
};

const GIMNASIO: OpcionMenu[] = [
  {
    ruta: '/profesores',
    texto: 'Profesores',
    icono: 'profesores',
    detalle: 'Equipo y postulaciones',
  },
  {
    ruta: '/personal',
    texto: 'Personal',
    icono: 'personal',
    detalle: 'Invitar a recepción y diseño',
  },
  {
    ruta: '/planes',
    texto: 'Planes y precios',
    icono: 'planes',
    detalle: 'Cuotas, paquetes y aumentos',
  },
  {
    ruta: '/cobros',
    texto: 'Cobros',
    icono: 'cobros',
    detalle: 'Vencimiento, recargos y medios de pago',
  },
  {
    ruta: '/kiosco/terminales',
    texto: 'Kiosco (tablets)',
    icono: 'kiosco',
    detalle: 'Habilitar tablets de ingreso',
  },
];

const PAGINA_WEB: OpcionMenu[] = [
  {
    ruta: '/pagina',
    texto: 'Editar la página',
    icono: 'pagina',
    detalle: 'Textos, bloques y colores',
  },
  { ruta: '/fotos', texto: 'Fotos de la página', icono: 'fotos', detalle: 'Subir y ordenar fotos' },
];

export const INICIO: OpcionMenu = {
  ruta: '/ingresar',
  texto: 'Inicio',
  icono: 'inicio',
  detalle: '',
};

const tiene = (roles: readonly string[], ...buscados: string[]) =>
  roles.some((r) => buscados.includes(r));

/** Los grupos del menú, en el orden en que se muestran. Un grupo sin opciones no aparece. */
export function menuPara(roles: readonly string[]): GrupoMenu[] {
  const grupos: GrupoMenu[] = [];
  if (tiene(roles, 'ALUMNO')) {
    grupos.push({ titulo: 'Mi entrenamiento', opciones: ALUMNO });
  }
  if (tiene(roles, 'ADMINISTRADOR', 'RECEPCION')) {
    grupos.push({ titulo: 'Mostrador', opciones: MOSTRADOR });
  }
  const entrenamiento: OpcionMenu[] = [];
  if (tiene(roles, 'PROFESOR', 'ADMINISTRADOR')) {
    entrenamiento.push(...ENTRENAMIENTO);
  }
  if (tiene(roles, 'PROFESOR')) {
    entrenamiento.push(MI_PERFIL);
  }
  if (entrenamiento.length) {
    grupos.push({ titulo: 'Entrenamiento', opciones: entrenamiento });
  }
  if (tiene(roles, 'ADMINISTRADOR')) {
    grupos.push({ titulo: 'Gimnasio', opciones: GIMNASIO });
  }
  if (tiene(roles, 'DISENADOR', 'SUPERADMIN')) {
    grupos.push({ titulo: 'Página web', opciones: PAGINA_WEB });
  }
  return grupos;
}

/**
 * Las pestañas de abajo en el celular: solo para quien únicamente entrena (el alumno usa la app con el pulgar, en el
 * gimnasio). El personal tiene más opciones de las que entran abajo: usa el menú desplegable.
 */
export function pestanasPara(roles: readonly string[]): OpcionMenu[] {
  const soloEntrena = roles.length > 0 && roles.every((r) => r === 'ALUMNO');
  if (!soloEntrena) {
    return [];
  }
  return [
    INICIO,
    { ...ALUMNO[0], texto: 'Rutina' },
    { ...ALUMNO[1], texto: 'Progreso' },
    { ...ALUMNO[2], texto: 'PIN' },
  ];
}

/** Cómo se presenta el rol en el saludo ("Recepción", "Profesor"…). El de más responsabilidad primero. */
export function rolPrincipal(roles: readonly string[]): string {
  const orden: [string, string][] = [
    ['SUPERADMIN', 'Superadmin'],
    ['ADMINISTRADOR', 'Administración'],
    ['RECEPCION', 'Recepción'],
    ['PROFESOR', 'Profesor/a'],
    ['DISENADOR', 'Diseño'],
    ['ALUMNO', 'Alumno/a'],
  ];
  return orden.find(([rol]) => roles.includes(rol))?.[1] ?? '';
}
