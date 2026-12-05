import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Location } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { SesionService } from '../sesion/sesion.service';
import { PaginaSoporte } from './pagina-soporte';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('PaginaSoporte (/soporte#t=..., "Entrar a Gym X")', () => {
  let fixture: ComponentFixture<PaginaSoporte>;
  let http: HttpTestingController;

  async function abrirCon(fragmento: string | null): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaSoporte],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { fragment: fragmento } } },
        // La carga inicial de la app (gimnasio, CSRF, usuario) no es lo que se prueba acá.
        {
          provide: SesionService,
          useValue: {
            esperarCarga: vi.fn().mockResolvedValue(undefined),
            alQuedarAdentro: vi.fn().mockResolvedValue(undefined),
          },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(Location).go('/soporte#' + (fragmento ?? ''));
    fixture = TestBed.createComponent(PaginaSoporte);
    fixture.detectChanges();
    await esperar();
  }

  afterEach(() => http.verify());

  const texto = () => (fixture.nativeElement as HTMLElement).textContent ?? '';

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('canjea el pase, carga la sesión, va al inicio y borra el pase de la barra', async () => {
    const navegar = vi.spyOn(Router.prototype, 'navigateByUrl').mockResolvedValue(true);
    await abrirCon('t=PASE');
    expect(TestBed.inject(Location).path(true)).toBe('/soporte');

    const pedido = http.expectOne('/api/soporte/canjear');
    expect(pedido.request.body).toEqual({ token: 'PASE' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();

    expect(TestBed.inject(SesionService).alQuedarAdentro).toHaveBeenCalled();
    expect(navegar).toHaveBeenCalledWith('/ingresar');
    navegar.mockRestore();
  });

  it('un pase vencido o usado lo dice y sugiere volver al panel', async () => {
    await abrirCon('t=VIEJO');
    http.expectOne('/api/soporte/canjear').flush(null, { status: 404, statusText: 'Not Found' });
    await refrescar();

    expect(texto()).toContain('El pase no es válido o ya venció');
    expect(texto()).toContain('Volvé al panel');
  });

  it('sin pase no llama al backend', async () => {
    await abrirCon(null);
    await refrescar();

    expect(texto()).toContain('El pase no es válido o ya venció');
  });
});
