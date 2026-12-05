import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { PaginaRutinas } from './pagina-rutinas';
import { AlumnoBuscado, ResumenRutina } from './rutinas.service';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const ANA: AlumnoBuscado = {
  id: 7,
  nombre: 'Ana',
  apellido: 'Pérez',
  email: 'ana@x.com',
  estado: 'ACTIVO',
};
const FUERZA: ResumenRutina = {
  id: 3,
  nombre: 'Fuerza 3 días',
  objetivo: null,
  estado: 'ACTIVA',
  versionPublicada: 2,
  borradorPendiente: true,
  actualizadaEn: '2026-12-01T10:00:00Z',
};

describe('PaginaRutinas (/rutinas)', () => {
  let fixture: ComponentFixture<PaginaRutinas>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaRutinas],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaRutinas);
    fixture.detectChanges();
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

  async function elegirAna(): Promise<void> {
    escribir('input[name=buscar]', 'pere');
    await esperar(300);
    const pedido = http.expectOne((r) => r.url === '/api/rutinas/alumnos');
    expect(pedido.request.params.get('q')).toBe('pere');
    pedido.flush([ANA]);
    await refrescar();
    boton('Pérez, Ana').click();
    await esperar();
    const rutinas = http.expectOne((r) => r.url === '/api/rutinas');
    expect(rutinas.request.params.get('alumnoId')).toBe('7');
    rutinas.flush([FUERZA]);
    await refrescar();
  }

  it('busca al alumno y muestra sus rutinas con el estado de publicación', async () => {
    await elegirAna();
    expect(texto()).toContain('Fuerza 3 días');
    expect(texto()).toContain('Publicada (versión 2)');
    expect(texto()).toContain('con cambios sin publicar');
  });

  it('crea una rutina y abre el editor', async () => {
    await elegirAna();
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    escribir('input[name=nombre]', 'Hipertrofia');
    await refrescar();
    boton('Crear y armar').click();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/rutinas' });
    expect(pedido.request.body).toEqual({ alumnoId: 7, nombre: 'Hipertrofia', objetivo: null });
    pedido.flush({ id: 9 });
    await refrescar();
    expect(navegar).toHaveBeenCalledWith(['/rutinas', 9]);
  });
});
