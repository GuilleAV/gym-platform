import { fechaCorta, hoyIso, leerMonto, pesos } from './planes.service';

describe('montos y fechas de los planes', () => {
  it('lee montos como se escriben en Argentina', () => {
    expect(leerMonto('30000')).toBe(30000);
    expect(leerMonto('30.000')).toBe(30000);
    expect(leerMonto('1.250.000')).toBe(1250000);
    expect(leerMonto('30.000,50')).toBe(30000.5);
    expect(leerMonto('$ 30000,5')).toBe(30000.5);
    expect(leerMonto('30.5')).toBe(30.5);
  });

  it('rechaza lo que no es un número', () => {
    expect(leerMonto('')).toBeNull();
    expect(leerMonto('   ')).toBeNull();
    expect(leerMonto('treinta mil')).toBeNull();
    expect(leerMonto('-100')).toBeNull();
    expect(leerMonto('1,2,3')).toBeNull();
  });

  it('muestra pesos con el formato local', () => {
    const texto = pesos(30000.5).replace(/\s/g, ' ');
    expect(texto).toContain('30.000,50');
    expect(texto).toContain('$');
    expect(pesos(30000).replace(/\s/g, ' ')).toMatch(/30\.000$/);
  });

  it('da vuelta la fecha sin correrse un día por la zona horaria', () => {
    expect(fechaCorta('2027-03-01')).toBe('01/03/2027');
  });

  it('arma la fecha de hoy con dos dígitos', () => {
    expect(hoyIso(new Date(2027, 0, 5))).toBe('2027-01-05');
  });
});
