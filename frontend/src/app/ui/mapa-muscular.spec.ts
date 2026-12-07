import { TestBed } from '@angular/core/testing';
import { CODIGOS_DIBUJADOS, MapaMuscular, NOMBRES_MUSCULOS } from './mapa-muscular';

describe('MapaMuscular', () => {
  function crear(entradas: Record<string, unknown>) {
    const fixture = TestBed.createComponent(MapaMuscular);
    for (const [k, v] of Object.entries(entradas)) {
      fixture.componentRef.setInput(k, v);
    }
    fixture.detectChanges();
    return fixture;
  }
  const zonas = (el: HTMLElement, codigo: string) =>
    Array.from(el.querySelectorAll(`[data-musculo="${codigo}"]`));

  it('dibuja los 20 músculos de la base de datos (ninguno queda sin zona)', () => {
    expect([...CODIGOS_DIBUJADOS].sort()).toEqual(Object.keys(NOMBRES_MUSCULOS).sort());
  });

  it('pinta fuerte los principales y suave los secundarios, a los dos lados del cuerpo', () => {
    const el = crear({ principales: ['CUADRICEPS', 'GLUTEOS'], secundarios: ['ISQUIOTIBIALES'] })
      .nativeElement as HTMLElement;
    const cuadriceps = zonas(el, 'CUADRICEPS');
    expect(cuadriceps).toHaveLength(2); // izquierda y derecha
    expect(cuadriceps.every((z) => z.classList.contains('principal'))).toBe(true);
    expect(zonas(el, 'ISQUIOTIBIALES')[0].classList.contains('secundario')).toBe(true);
    expect(zonas(el, 'PECTORAL')[0].classList.contains('principal')).toBe(false);
  });

  it('si un músculo está en las dos listas, gana principal', () => {
    const el = crear({ principales: ['BICEPS'], secundarios: ['BICEPS'] })
      .nativeElement as HTMLElement;
    expect(zonas(el, 'BICEPS')[0].classList.contains('principal')).toBe(true);
  });

  it('describe en texto lo que trabaja (lectores de pantalla) y lo muestra en la leyenda', () => {
    const el = crear({
      principales: ['PECTORAL'],
      secundarios: ['TRICEPS', 'DELTOIDES_ANTERIOR'],
      conLeyenda: true,
    }).nativeElement as HTMLElement;
    expect(el.querySelector('svg')!.getAttribute('aria-label')).toBe(
      'Principales: Pectoral. Secundarios: Tríceps, Deltoides anterior',
    );
    expect(el.querySelectorAll('.leyenda li')).toHaveLength(3);
  });

  it('el corazón aparece solo si el ejercicio es cardiovascular', () => {
    expect(zonas(crear({}).nativeElement, 'CARDIOVASCULAR')).toHaveLength(0);
    expect(
      zonas(crear({ principales: ['CARDIOVASCULAR'] }).nativeElement, 'CARDIOVASCULAR'),
    ).toHaveLength(1);
  });

  it('interactivo: tocar un músculo avisa cuál es; si no, no hace nada', () => {
    const fixture = crear({ interactivo: true });
    const elegidos: string[] = [];
    fixture.componentInstance.elegir.subscribe((m) => elegidos.push(m));
    (zonas(fixture.nativeElement, 'DORSAL')[0] as SVGElement).dispatchEvent(new Event('click'));
    expect(elegidos).toEqual(['DORSAL']);

    const quieto = crear({});
    const nada: string[] = [];
    quieto.componentInstance.elegir.subscribe((m) => nada.push(m));
    (zonas(quieto.nativeElement, 'DORSAL')[0] as SVGElement).dispatchEvent(new Event('click'));
    expect(nada).toEqual([]);
  });

  it('usa los nombres del servidor si llegan', () => {
    const el = crear({
      principales: ['PECTORAL'],
      nombres: new Map([['PECTORAL', 'Pecho']]),
    }).nativeElement as HTMLElement;
    expect(el.querySelector('svg')!.getAttribute('aria-label')).toBe('Principales: Pecho');
  });
});
