import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SesionService } from '../sesion/sesion.service';
import { Turno } from './cobros.service';
import { PaginaCaja } from './pagina-caja';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const ABIERTO: Turno = {
  id: 3,
  actor: 'usuario:2',
  abiertaMs: Date.now(),
  montoInicial: 5000,
  efectivoCobrado: 30000,
  esperado: 35000,
  cerradaMs: null,
  contado: null,
  diferencia: null,
  cobros: [
    {
      pagoId: 9,
      alumnoId: 7,
      alumno: 'Pérez, Ana',
      monto: 30000,
      cobradoMs: Date.now(),
      anulado: false,
    },
  ],
};

describe('PaginaCaja (/caja)', () => {
  let fixture: ComponentFixture<PaginaCaja>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const refrescar = async () => {
    await esperar();
    fixture.detectChanges();
  };
  const escribir = (nombre: string, valor: string) => {
    const campo = raiz().querySelector<HTMLInputElement>(`input[name=${nombre}]`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  };

  async function crear(turno: Turno | null, roles = ['RECEPCION']): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaCaja],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SesionService).usuario.set({
      email: 'r@x.com',
      nombre: 'R',
      gimnasio: 'g',
      roles,
    });
    fixture = TestBed.createComponent(PaginaCaja);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/caja/turno').flush(turno);
    if (roles.includes('ADMINISTRADOR')) {
      await esperar();
      http.expectOne('/api/caja/turnos').flush([]);
    }
    await refrescar();
  }

  afterEach(() => http.verify());

  it('sin caja abierta, la abre con el efectivo inicial', async () => {
    await crear(null);
    escribir('inicial', '5.000');
    raiz().querySelector('form[aria-label="Abrir caja"]')!.dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/caja/turno/abrir' });
    expect(pedido.request.body).toEqual({ monto: 5000 });
    pedido.flush(ABIERTO, { status: 201, statusText: 'Created' });
    await esperar();
    http.expectOne('/api/caja/turno').flush(ABIERTO);
    await refrescar();
    expect(texto()).toContain('Caja abierta');
    expect(texto()).toMatch(/Tendría que haber \$\s?35\.000/);
    expect(texto()).toContain('Pérez, Ana');
  });

  it('al cerrar muestra la diferencia del arqueo', async () => {
    await crear(ABIERTO);
    escribir('contado', '34900');
    raiz().querySelector('form[aria-label="Cerrar caja"]')!.dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/caja/turno/cerrar' });
    expect(pedido.request.body).toEqual({ monto: 34900 });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/caja/turno').flush(null);
    await refrescar();
    expect(texto()).toMatch(/diferencia de -?\$\s?-?100/);
  });

  it('el administrador ve los últimos turnos de todos', async () => {
    await crear(null, ['ADMINISTRADOR']);
    expect(texto()).toContain('Últimos turnos');
  });
});
