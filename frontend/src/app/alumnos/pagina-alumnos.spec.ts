import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FilaAlumno } from './alumnos.service';
import { PaginaAlumnos } from './pagina-alumnos';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const ANA: FilaAlumno = {
  id: 7,
  nombre: 'Ana',
  apellido: 'Pérez',
  email: 'ana@x.com',
  celular: '1155550000',
  dni: '30123456',
  estado: 'ACTIVO',
  tieneCuenta: true,
};

describe('PaginaAlumnos (/alumnos)', () => {
  let fixture: ComponentFixture<PaginaAlumnos>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaAlumnos],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaAlumnos);
    fixture.detectChanges();
    await esperar();
  });

  afterEach(() => http.verify());

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('lista los alumnos con su estado y pagina de a 25', async () => {
    const pedido = http.expectOne((r) => r.url === '/api/alumnos');
    expect(pedido.request.params.get('pagina')).toBe('0');
    pedido.flush({ alumnos: [ANA], total: 30, pagina: 0, porPagina: 25 });
    await refrescar();
    expect(raiz().textContent).toContain('Pérez, Ana');
    expect(raiz().textContent).toContain('DNI 30123456');
    expect(raiz().textContent).toContain('Página 1 de 2');

    Array.from(raiz().querySelectorAll('button'))
      .find((b) => b.textContent?.includes('Siguiente'))!
      .click();
    await esperar();
    const segunda = http.expectOne((r) => r.url === '/api/alumnos');
    expect(segunda.request.params.get('pagina')).toBe('1');
    segunda.flush({ alumnos: [], total: 30, pagina: 1, porPagina: 25 });
    await refrescar();
    expect(raiz().textContent).toContain('Página 2 de 2');
  });

  it('busca (esperando a que termine de tipear) y filtra por estado', async () => {
    http
      .expectOne((r) => r.url === '/api/alumnos')
      .flush({ alumnos: [], total: 0, pagina: 0, porPagina: 25 });
    const buscador = raiz().querySelector<HTMLInputElement>('input[name=buscar]')!;
    buscador.value = 'pe';
    buscador.dispatchEvent(new Event('input'));
    buscador.value = 'perez';
    buscador.dispatchEvent(new Event('input'));
    await esperar(350);
    const busqueda = http.expectOne((r) => r.url === '/api/alumnos');
    expect(busqueda.request.params.get('q')).toBe('perez');
    busqueda.flush({ alumnos: [ANA], total: 1, pagina: 0, porPagina: 25 });

    const estado = raiz().querySelector<HTMLSelectElement>('select[name=estado]')!;
    estado.value = 'INACTIVO';
    estado.dispatchEvent(new Event('change'));
    await esperar();
    const filtro = http.expectOne((r) => r.url === '/api/alumnos');
    expect(filtro.request.params.get('estado')).toBe('INACTIVO');
    expect(filtro.request.params.get('q')).toBe('perez');
    filtro.flush({ alumnos: [], total: 0, pagina: 0, porPagina: 25 });
    await refrescar();
    expect(raiz().textContent).toContain('No hay alumnos con ese criterio');
  });
});
