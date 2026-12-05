import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaProgreso } from './pagina-progreso';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

describe('PaginaProgreso (/progreso)', () => {
  let fixture: ComponentFixture<PaginaProgreso>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaProgreso],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaProgreso);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('grafica el peso máximo por día y lo repite en una tabla', async () => {
    await esperar();
    http
      .expectOne('/api/mi-entrenamiento/progreso')
      .flush([{ ejercicioId: 1, nombre: 'Sentadilla con barra', medida: 'REPETICIONES', dias: 2 }]);
    await esperar();
    http.expectOne('/api/mi-entrenamiento/progreso/1').flush([
      {
        fecha: '2026-11-28',
        pesoMaximo: 40,
        repeticionesMaximas: 10,
        segundosMaximos: null,
        volumen: 720,
        series: 2,
      },
      {
        fecha: '2026-12-05',
        pesoMaximo: 45,
        repeticionesMaximas: 10,
        segundosMaximos: null,
        volumen: 810,
        series: 2,
      },
    ]);
    await refrescar();
    expect(raiz().textContent).toContain('peso máximo por día (kg)');
    expect(raiz().querySelectorAll('circle.punto').length).toBe(2);
    expect(raiz().querySelector('polyline')).not.toBeNull();
    expect(raiz().querySelectorAll('tbody tr').length).toBe(2);
    expect(raiz().textContent).toContain('45 kg · 10 reps');
  });

  it('sin series anotadas lo explica', async () => {
    await esperar();
    http.expectOne('/api/mi-entrenamiento/progreso').flush([]);
    await refrescar();
    expect(raiz().textContent).toContain('Todavía no anotaste series');
  });
});
