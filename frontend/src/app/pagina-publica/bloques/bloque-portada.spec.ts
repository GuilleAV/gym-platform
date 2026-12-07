import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Portada } from '../pagina.modelos';
import { BloquePortada } from './bloque-portada';

const FOTOS = ['f1', 'f2', 'f3'];
const portada = (extra: Partial<Portada> = {}): Portada => ({
  tipo: 'PORTADA',
  visible: true,
  titulo: 'DARE',
  fotos: FOTOS,
  ...extra,
});

describe('BloquePortada (carrusel)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });
  afterEach(() => vi.useRealTimers());

  function crear(bloque: Portada) {
    const fixture = TestBed.createComponent(BloquePortada);
    fixture.componentRef.setInput('bloque', bloque);
    fixture.detectChanges();
    TestBed.tick(); // corre afterNextRender: recién ahí arranca el movimiento
    fixture.detectChanges();
    return fixture;
  }
  const activa = (el: HTMLElement) =>
    Array.from(el.querySelectorAll('.fundido img')).findIndex((i) =>
      i.classList.contains('activa'),
    );
  const avanzar = (fixture: ReturnType<typeof crear>, ms: number) => {
    vi.advanceTimersByTime(ms);
    TestBed.tick();
    fixture.detectChanges();
  };

  it('con fundido, cambia de foto sola cada 6 segundos y da la vuelta', () => {
    const fixture = crear(portada());
    const el = fixture.nativeElement as HTMLElement;
    expect(activa(el)).toBe(0);
    avanzar(fixture, 6000);
    expect(activa(el)).toBe(1);
    avanzar(fixture, 6000);
    avanzar(fixture, 6000);
    expect(activa(el)).toBe(0);
  });

  it('respeta la velocidad que eligió el gimnasio', () => {
    const fixture = crear(portada({ velocidad: 'LENTA' }));
    avanzar(fixture, 6000);
    expect(activa(fixture.nativeElement)).toBe(0);
    avanzar(fixture, 3000);
    expect(activa(fixture.nativeElement)).toBe(1);
  });

  it('baja las fotos de a una: al principio solo la primera y la siguiente', () => {
    const fixture = crear(portada({ fotos: ['f1', 'f2', 'f3', 'f4', 'f5'] }));
    expect(fixture.nativeElement.querySelectorAll('.fundido img')).toHaveLength(2);
    avanzar(fixture, 6000);
    expect(fixture.nativeElement.querySelectorAll('.fundido img')).toHaveLength(3);
  });

  it('se pausa con el botón, con el mouse encima y con el foco del teclado', () => {
    const fixture = crear(portada());
    const el = fixture.nativeElement as HTMLElement;
    (el.querySelector('.pausa') as HTMLButtonElement).click();
    fixture.detectChanges();
    avanzar(fixture, 20000);
    expect(activa(el)).toBe(0);
    (el.querySelector('.pausa') as HTMLButtonElement).click();
    fixture.detectChanges();

    const encima = new Event('pointerenter') as PointerEvent;
    Object.defineProperty(encima, 'pointerType', { value: 'mouse' });
    el.dispatchEvent(encima);
    fixture.detectChanges();
    avanzar(fixture, 20000);
    expect(activa(el)).toBe(0);
    expect(fixture.componentInstance.avanzando()).toBe(false);

    const afuera = new Event('pointerleave') as PointerEvent;
    Object.defineProperty(afuera, 'pointerType', { value: 'mouse' });
    el.dispatchEvent(afuera);
    el.dispatchEvent(new Event('focusin'));
    fixture.detectChanges();
    expect(fixture.componentInstance.avanzando()).toBe(false);
  });

  it('manual: no se mueve sola, pero los puntitos cambian la foto', () => {
    const fixture = crear(portada({ movimiento: 'MANUAL' }));
    const el = fixture.nativeElement as HTMLElement;
    avanzar(fixture, 20000);
    expect(activa(el)).toBe(0);
    expect(el.querySelector('.pausa')).toBeNull();
    (el.querySelectorAll('.punto')[2] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(activa(el)).toBe(2);
    expect(el.querySelectorAll('.punto')[2].getAttribute('aria-current')).toBe('true');
  });

  it('con una sola foto no hay controles ni movimiento', () => {
    const fixture = crear(portada({ fotos: ['f1'] }));
    expect(fixture.nativeElement.querySelector('.controles')).toBeNull();
    expect(fixture.componentInstance.avanzando()).toBe(false);
  });

  it('si la persona pidió "reducir movimiento", no avanza sola', () => {
    const original = window.matchMedia;
    window.matchMedia = ((q: string) => ({
      matches: q.includes('reduce'),
    })) as typeof window.matchMedia;
    try {
      const fixture = crear(portada());
      expect(fixture.componentInstance.avanzando()).toBe(false);
    } finally {
      window.matchMedia = original;
    }
  });

  it('con "deslizar" usa la tira que se mueve de costado', () => {
    const fixture = crear(portada({ efecto: 'DESLIZAR' }));
    expect(fixture.nativeElement.querySelector('.tira')).toBeTruthy();
    expect(fixture.nativeElement.querySelectorAll('.tira img')).toHaveLength(3);
  });
});
