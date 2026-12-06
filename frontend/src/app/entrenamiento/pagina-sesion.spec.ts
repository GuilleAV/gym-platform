import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { SesionEntrenamiento } from './mi-entrenamiento.service';
import { PaginaSesion } from './pagina-sesion';
import { PantallaSesion } from './sesion-entrenamiento';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const SESION: SesionEntrenamiento = {
  id: 8,
  rutinaId: 3,
  rutina: 'Fuerza',
  numeroVersion: 2,
  fecha: '2026-12-05',
  estado: 'EN_CURSO',
  version: 4,
  plan: {
    id: 1,
    nombre: 'Día A',
    ejercicios: [
      {
        id: 50,
        ejercicioId: 1,
        nombre: 'Sentadilla con barra',
        medida: 'REPETICIONES',
        equipo: 'BARRA',
        descansoSeg: 90,
        nota: 'Bajar lento',
        videoUrl: null,
        videoPropio: null,
        series: [
          { numero: 1, repeticiones: 10, segundos: null, pesoSugerido: 40 },
          { numero: 2, repeticiones: 8, segundos: null, pesoSugerido: 45 },
        ],
      },
    ],
  },
  series: [{ rutinaEjercicioId: 50, numero: 1, repeticiones: 10, segundos: null, peso: 42.5 }],
  laVezPasada: {
    '1': [{ rutinaEjercicioId: 20, numero: 1, repeticiones: 10, segundos: null, peso: 40 }],
  },
};

describe('PaginaSesion (/entrenar/sesion/:id)', () => {
  let fixture: ComponentFixture<PaginaSesion>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaSesion],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '8' }) } },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaSesion);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/mi-entrenamiento/sesiones/8').flush(SESION);
    await refrescar();
  });

  afterEach(() => {
    fixture.destroy(); // para el reloj del descanso
    http.verify();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const botones = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).filter((b) => (b.textContent ?? '').trim() === t);
  const campo = (etiqueta: string) =>
    raiz().querySelector<HTMLInputElement>(`input[aria-label="${etiqueta}"]`)!;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('muestra lo indicado, lo ya anotado y la vez pasada', () => {
    expect(texto()).toContain('Bajar lento');
    expect(texto()).toContain('(10 × 40 kg)');
    expect(texto()).toContain('La vez pasada: 10 × 40 kg');
    // La serie 1 muestra lo anotado (42,5); la 2 arranca con lo indicado.
    expect(campo('Sentadilla con barra serie 1').value).toBe('10');
    expect(campo('Sentadilla con barra serie 2').value).toBe('8');
  });

  it('guarda una serie con el número de versión y arranca el descanso', async () => {
    const reps = campo('Sentadilla con barra serie 2');
    reps.value = '7';
    reps.dispatchEvent(new Event('input'));
    botones('✓')[1].click();
    await esperar();
    const pedido = http.expectOne({
      method: 'PUT',
      url: '/api/mi-entrenamiento/sesiones/8/series',
    });
    expect(pedido.request.body).toEqual({
      rutinaEjercicioId: 50,
      numero: 2,
      repeticiones: 7,
      segundos: null,
      peso: 45,
      version: 4,
    });
    pedido.flush({ version: 5 });
    await refrescar();
    expect(texto()).toContain('Descanso: 90 s');
    expect(botones('Borrar').length).toBe(2);
  });

  it('si otro dispositivo anotó antes, recarga en vez de pisar', async () => {
    botones('✓')[1].click();
    await esperar();
    http
      .expectOne({ method: 'PUT', url: '/api/mi-entrenamiento/sesiones/8/series' })
      .flush({ error: 'x', version: 6 }, { status: 409, statusText: 'Conflict' });
    await esperar();
    http.expectOne('/api/mi-entrenamiento/sesiones/8').flush({ ...SESION, version: 6 });
    await refrescar();
    expect(texto()).toContain('desde otro dispositivo');
  });

  it('termina el entrenamiento y lleva al progreso', async () => {
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    botones('Terminar entrenamiento')[0].click();
    await esperar();
    const pedido = http.expectOne({
      method: 'POST',
      url: '/api/mi-entrenamiento/sesiones/8/terminar',
    });
    expect(pedido.request.body).toEqual({ version: 4 });
    pedido.flush({ version: 5 });
    await refrescar();
    expect(navegar).toHaveBeenCalledWith(['/progreso']);
  });

  it('se sincroniza sola: si otro dispositivo anotó algo (versión nueva), la pantalla lo muestra', async () => {
    const pantalla = fixture.debugElement.query(By.directive(PantallaSesion))
      .componentInstance as unknown as {
      refrescar(): Promise<void>;
    };
    const refresco = pantalla.refrescar();
    await esperar();
    http.expectOne('/api/mi-entrenamiento/sesiones/8').flush({
      ...SESION,
      version: 5,
      series: [
        ...SESION.series,
        { rutinaEjercicioId: 50, numero: 2, repeticiones: 8, segundos: null, peso: 47.5 },
      ],
    });
    await refresco;
    await refrescar();
    expect(campo('Sentadilla con barra serie 2').value).toBe('8');
    expect(botones('Borrar').length).toBe(2);
  });
});
