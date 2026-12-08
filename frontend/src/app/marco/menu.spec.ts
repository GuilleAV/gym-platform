import { menuPara, pestanasPara, rolPrincipal } from './menu';

const rutas = (roles: string[]) => menuPara(roles).flatMap((g) => g.opciones.map((o) => o.ruta));

describe('menú según el rol', () => {
  it('el alumno ve solo lo suyo', () => {
    expect(rutas(['ALUMNO'])).toEqual(['/entrenar', '/progreso', '/mi-kiosco']);
  });

  it('la recepción ve el mostrador, pero no personal, profesores ni la página', () => {
    expect(rutas(['RECEPCION'])).toEqual(['/recepcion', '/alumnos', '/caja']);
  });

  it('el administrador ve mostrador, entrenamiento y gimnasio, pero no las fotos de la página', () => {
    const r = rutas(['ADMINISTRADOR']);
    expect(r).toContain('/recepcion');
    expect(r).toContain('/rutinas');
    expect(r).toContain('/personal');
    expect(r).toContain('/kiosco/terminales');
    expect(r).toContain('/planes');
    expect(r).toContain('/cobros');
    expect(r).toContain('/caja');
    expect(r).not.toContain('/fotos');
    expect(r).not.toContain('/mi-perfil');
  });

  it('el profesor arma rutinas y tiene su perfil', () => {
    expect(rutas(['PROFESOR'])).toEqual(['/rutinas', '/ejercicios', '/mi-perfil']);
  });

  it('el diseñador y el superadmin ven la página web', () => {
    expect(rutas(['DISENADOR'])).toEqual(['/pagina', '/fotos']);
    expect(rutas(['SUPERADMIN'])).toEqual(['/pagina', '/fotos']);
  });

  it('roles combinados suman grupos sin repetir', () => {
    const r = rutas(['PROFESOR', 'ADMINISTRADOR']);
    expect(new Set(r).size).toBe(r.length);
  });

  it('sin roles, no hay menú', () => {
    expect(menuPara([])).toEqual([]);
  });

  it('las pestañas de abajo son solo para quien únicamente entrena', () => {
    expect(pestanasPara(['ALUMNO']).map((p) => p.ruta)).toEqual([
      '/ingresar',
      '/entrenar',
      '/progreso',
      '/mi-kiosco',
    ]);
    expect(pestanasPara(['ALUMNO', 'PROFESOR'])).toEqual([]);
    expect(pestanasPara([])).toEqual([]);
  });

  it('presenta el rol de más responsabilidad', () => {
    expect(rolPrincipal(['ALUMNO', 'ADMINISTRADOR'])).toBe('Administración');
    expect(rolPrincipal(['RECEPCION'])).toBe('Recepción');
    expect(rolPrincipal([])).toBe('');
  });
});
