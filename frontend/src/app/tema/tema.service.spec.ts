import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TemaService } from './tema.service';

const DARE = {
  logo: null,
  colorPrincipal: '#96F500',
  colorSecundario: '#FFFFFF',
  modo: 'OSCURO' as const,
};

describe('TemaService', () => {
  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
  });
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('arranca neutro y pide el tema del gimnasio una sola vez', async () => {
    const tema = TestBed.inject(TemaService);
    expect(tema.conocido()).toBe(false);
    const a = tema.asegurar();
    void tema.asegurar(); // un segundo pedido no sale: usa el mismo
    TestBed.inject(HttpTestingController)
      .expectOne('/api/pagina')
      .flush({ gimnasio: 'DARE', tema: DARE, bloques: [], publicada: true });
    await a;
    expect(tema.modo()).toBe('OSCURO');
    expect(tema.variables()['--texto-sobre-principal']).toBe('#111111');
  });

  it('recuerda el último tema del dominio para no "parpadear" en la próxima visita', async () => {
    const tema = TestBed.inject(TemaService);
    tema.usar({ tema: DARE });
    expect(JSON.parse(localStorage.getItem('gym.tema')!).colorPrincipal).toBe('#96F500');

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const otraVisita = TestBed.inject(TemaService);
    expect(otraVisita.tema().colorPrincipal).toBe('#96F500');
    expect(otraVisita.modo()).toBe('OSCURO');
  });

  it('si lo guardado está roto, lo ignora', () => {
    localStorage.setItem('gym.tema', '{no es json');
    expect(TestBed.inject(TemaService).conocido()).toBe(false);
  });

  it('si el pedido falla, sigue con el que tenía (el tema es decorativo)', async () => {
    const tema = TestBed.inject(TemaService);
    const pedido = tema.asegurar();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/pagina')
      .flush(null, { status: 500, statusText: 'Error' });
    await pedido;
    expect(tema.tema().colorPrincipal).toBe('#344054');
  });
});
