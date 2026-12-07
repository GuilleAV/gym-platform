import { avisosDeContraste, contraste, textoSobreColor, variablesDelTema } from './colores';

describe('colores del tema', () => {
  it('calcula el contraste como WCAG (negro sobre blanco = 21)', () => {
    expect(contraste('#000000', '#FFFFFF')).toBeCloseTo(21, 0);
    expect(contraste('#777777', '#777777')).toBe(1);
    expect(contraste('no-es-color', '#FFFFFF')).toBe(1);
  });

  it('elige texto negro sobre el lima de DARE y blanco sobre el azul de Gym Norte', () => {
    expect(textoSobreColor('#96F500')).toBe('#111111');
    expect(textoSobreColor('#1D4ED8')).toBe('#FFFFFF');
    expect(textoSobreColor('#DC2626')).toBe('#FFFFFF');
  });

  it('en modo oscuro el fondo es negro y el lima sirve para enlaces y títulos', () => {
    const v = variablesDelTema({
      logo: null,
      colorPrincipal: '#96f500',
      colorSecundario: '#FFFFFF',
      modo: 'OSCURO',
    });
    expect(v['--fondo']).toBe('#0A0A0A');
    expect(v['--texto']).toBe('#F5F5F5');
    expect(v['--color-principal']).toBe('#96F500');
    expect(v['--texto-sobre-principal']).toBe('#111111');
    expect(v['--color-enlace']).toBe('#96F500');
  });

  it('si el principal no se lee sobre blanco, los enlaces usan el color del texto', () => {
    const v = variablesDelTema({
      logo: null,
      colorPrincipal: '#96F500',
      colorSecundario: '#FFFFFF',
    });
    expect(v['--fondo']).toBe('#F4F5F7'); // sin modo = claro (un backend viejo)
    expect(v['--color-enlace']).toBe('#111827');
    expect(v['--color-titulo']).toBe('#111827');
  });

  it('un color inválido no rompe la pantalla: usa el neutro', () => {
    const v = variablesDelTema({ logo: null, colorPrincipal: 'rojo', colorSecundario: '#FFF' });
    expect(v['--color-principal']).toBe('#344054');
    expect(v['--color-secundario']).toBe('#98A2B3');
  });

  it('avisa cuando el botón principal casi no se distingue del fondo', () => {
    expect(
      avisosDeContraste({
        logo: null,
        colorPrincipal: '#96F500',
        colorSecundario: '#FFFFFF',
        modo: 'CLARO',
      }),
    ).toHaveLength(1);
    expect(
      avisosDeContraste({
        logo: null,
        colorPrincipal: '#96F500',
        colorSecundario: '#FFFFFF',
        modo: 'OSCURO',
      }),
    ).toEqual([]);
    expect(
      avisosDeContraste({
        logo: null,
        colorPrincipal: '#1D4ED8',
        colorSecundario: '#F59E0B',
        modo: 'CLARO',
      }),
    ).toEqual([]);
  });
});
