import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Location } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { PaginaConfirmar } from './pagina-confirmar';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('PaginaConfirmar (/inscripcion/confirmar#t=…)', () => {
  let fixture: ComponentFixture<PaginaConfirmar>;
  let http: HttpTestingController;

  async function abrirCon(fragmento: string | null): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaConfirmar],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { fragment: fragmento } } },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(Location).go('/inscripcion/confirmar#' + (fragmento ?? ''));
    fixture = TestBed.createComponent(PaginaConfirmar);
    fixture.detectChanges();
    await esperar();
  }

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  afterEach(() => http.verify());
  const texto = () => (fixture.nativeElement as HTMLElement).textContent ?? '';

  it('confirma con el token del enlace y lo borra de la barra de direcciones', async () => {
    await abrirCon('t=TOKEN-1');
    expect(TestBed.inject(Location).path(true)).toBe('/inscripcion/confirmar');
    const pedido = http.expectOne('/api/inscripcion/confirmar');
    expect(pedido.request.body).toEqual({ token: 'TOKEN-1' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    expect(texto()).toContain('correo confirmado');
  });

  it('un enlace vencido o usado dice que no sirve y ofrece volver a inscribirse', async () => {
    await abrirCon('t=VIEJO');
    http
      .expectOne('/api/inscripcion/confirmar')
      .flush(null, { status: 404, statusText: 'Not Found' });
    await refrescar();
    expect(texto()).toContain('El enlace no sirve');
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('a[href="/inscripcion"]'),
    ).not.toBeNull();
  });

  it('sin token no le pregunta nada al servidor', async () => {
    await abrirCon(null);
    await refrescar();
    expect(texto()).toContain('El enlace no sirve');
  });
});
