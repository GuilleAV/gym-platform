import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { PaginaMiEntrenamiento } from './pagina-mi-entrenamiento';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

describe('PaginaMiEntrenamiento (/entrenar)', () => {
  let fixture: ComponentFixture<PaginaMiEntrenamiento>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaMiEntrenamiento],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaMiEntrenamiento);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('lista los días de su rutina y al tocar Empezar abre la sesión', async () => {
    await esperar();
    http.expectOne('/api/mi-entrenamiento').flush({
      sesionEnCurso: null,
      rutinas: [
        {
          id: 3,
          alumnoId: 7,
          alumno: 'Ana',
          nombre: 'Fuerza',
          objetivo: null,
          estado: 'ACTIVA',
          borrador: null,
          versiones: [],
          publicada: {
            id: 11,
            numero: 1,
            estado: 'PUBLICADA',
            vigenteDesde: null,
            vigenteHasta: null,
            publicadaEn: null,
            dias: [{ id: 21, nombre: 'Día A', ejercicios: [] }],
          },
        },
      ],
    });
    await refrescar();
    expect(raiz().textContent).toContain('Día A');
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    raiz().querySelector<HTMLButtonElement>('button')!.click();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/mi-entrenamiento/sesiones' });
    expect(pedido.request.body).toEqual({ diaId: 21 });
    pedido.flush({ id: 8 });
    await refrescar();
    expect(navegar).toHaveBeenCalledWith(['/entrenar/sesion', 8]);
  });

  it('cada día muestra el mapa de los músculos que trabaja', async () => {
    await esperar();
    http.expectOne('/api/mi-entrenamiento').flush({
      sesionEnCurso: null,
      rutinas: [
        {
          id: 3,
          alumnoId: 7,
          alumno: 'Ana',
          nombre: 'Fuerza',
          objetivo: null,
          estado: 'ACTIVA',
          borrador: null,
          versiones: [],
          publicada: {
            id: 11,
            numero: 1,
            estado: 'PUBLICADA',
            vigenteDesde: null,
            vigenteHasta: null,
            publicadaEn: null,
            dias: [
              {
                id: 21,
                nombre: 'Piernas',
                ejercicios: [{ principales: ['CUADRICEPS'], secundarios: ['GLUTEOS'] }],
              },
            ],
          },
        },
      ],
    });
    await refrescar();
    const mapa = raiz().querySelector('.dia app-mapa-muscular')!;
    expect(mapa.querySelector('svg')!.getAttribute('aria-label')).toBe(
      'Principales: Cuádriceps. Secundarios: Glúteos',
    );
  });

  it('sin rutina publicada le dice que la pida', async () => {
    await esperar();
    http.expectOne('/api/mi-entrenamiento').flush({ sesionEnCurso: null, rutinas: [] });
    await refrescar();
    expect(raiz().textContent).toContain('Pedísela a tu profesor');
  });
});
