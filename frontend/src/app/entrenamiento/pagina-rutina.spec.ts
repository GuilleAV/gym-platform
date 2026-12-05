import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { Ejercicio } from './ejercicios.service';
import { PaginaRutina } from './pagina-rutina';
import { DetalleRutina } from './rutinas.service';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const PLANCHA: Ejercicio = {
  id: 40,
  nombre: 'Plancha',
  descripcion: null,
  equipo: 'PESO_CORPORAL',
  medida: 'TIEMPO',
  origen: 'FABRICA',
  videoUrl: null,
  activo: true,
  principales: [],
  secundarios: [],
};

const PUBLICADA: DetalleRutina = {
  id: 3,
  alumnoId: 7,
  alumno: 'Pérez, Ana',
  nombre: 'Fuerza',
  objetivo: 'Ganar fuerza',
  estado: 'ACTIVA',
  publicada: {
    id: 11,
    numero: 1,
    estado: 'PUBLICADA',
    vigenteDesde: '2026-12-01',
    vigenteHasta: null,
    publicadaEn: '2026-12-01T10:00:00Z',
    dias: [
      {
        id: 1,
        nombre: 'Piernas',
        ejercicios: [
          {
            id: 5,
            ejercicioId: 1,
            nombre: 'Sentadilla con barra',
            medida: 'REPETICIONES',
            equipo: 'BARRA',
            descansoSeg: 90,
            nota: null,
            videoUrl: null,
            videoPropio: null,
            series: [{ numero: 1, repeticiones: 10, segundos: null, pesoSugerido: 40 }],
          },
        ],
      },
    ],
  },
  borrador: null,
  versiones: [{ id: 11, numero: 1, publicadaEn: '2026-12-01T10:00:00Z' }],
};

describe('PaginaRutina (/rutinas/:id)', () => {
  let fixture: ComponentFixture<PaginaRutina>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaRutina],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '3' }) } },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaRutina);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/rutinas/3').flush(PUBLICADA);
    await refrescar();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const boton = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => (b.textContent ?? '').includes(t))!;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function escribir(selector: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement>(selector)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  }

  it('arranca desde la versión publicada y no deja publicar sin cambios', () => {
    expect(texto()).toContain('Publicada: versión 1');
    expect(texto()).toContain('Sentadilla con barra');
    expect(texto()).toContain('Versión 1');
    expect(boton('Publicar').disabled).toBe(true);
    expect(boton('Guardar borrador').disabled).toBe(true);
  });

  it('agrega un ejercicio por tiempo, guarda el borrador y publica (manda segundos, no repeticiones)', async () => {
    boton('+ Ejercicio').click();
    await refrescar();
    escribir('input[name=buscarEjercicio]', 'plan');
    await esperar(300);
    http.expectOne((r) => r.url === '/api/ejercicios').flush([PLANCHA]);
    await refrescar();
    boton('Plancha').click();
    await refrescar();
    const segundos = raiz().querySelectorAll<HTMLInputElement>('input[max="7200"]');
    expect(segundos.length).toBe(3);
    segundos.forEach((campo) => {
      campo.value = '30';
      campo.dispatchEvent(new Event('input'));
    });
    await refrescar();

    boton('Publicar').click();
    await esperar();
    const guardar = http.expectOne({ method: 'PUT', url: '/api/rutinas/3/borrador' });
    const plancha = guardar.request.body.dias[0].ejercicios[1];
    expect(plancha.ejercicioId).toBe(40);
    expect(plancha.series).toEqual([
      { repeticiones: null, segundos: 30, pesoSugerido: null },
      { repeticiones: null, segundos: 30, pesoSugerido: null },
      { repeticiones: null, segundos: 30, pesoSugerido: null },
    ]);
    expect(guardar.request.body.vigenteDesde).toBe('2026-12-01');
    guardar.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/rutinas/3').flush({
      ...PUBLICADA,
      borrador: { ...PUBLICADA.publicada!, estado: 'BORRADOR', numero: null },
    });
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/rutinas/3/publicar' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/rutinas/3').flush(PUBLICADA);
    await refrescar();
    expect(texto()).toContain('Rutina publicada');
  });

  it('traduce los errores del servidor a algo que entiende el profesor', async () => {
    expect(boton('Quitar serie').disabled).toBe(true); // con una sola serie no se puede quitar
    escribir('input[max="100"]', '500');
    await refrescar();
    boton('Guardar borrador').click();
    await esperar();
    http
      .expectOne({ method: 'PUT', url: '/api/rutinas/3/borrador' })
      .flush(
        { errores: ['dias[0].ejercicios[0].series[0].repeticiones: entre 1 y 100'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await refrescar();
    expect(texto()).toContain('Día 1 · ejercicio 1 · serie 1 · repeticiones: entre 1 y 100');
  });
});
