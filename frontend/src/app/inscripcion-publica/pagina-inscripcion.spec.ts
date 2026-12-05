import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CARGAR_ALTCHA } from './campo-antirrobots';
import { PaginaInscripcion } from './pagina-inscripcion';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('PaginaInscripcion (/inscripcion)', () => {
  let fixture: ComponentFixture<PaginaInscripcion>;
  let http: HttpTestingController;
  let reinicios: number;

  beforeEach(async () => {
    reinicios = 0;
    await TestBed.configureTestingModule({
      imports: [PaginaInscripcion],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        // El widget real necesita Web Workers: en los tests no se carga y se simulan sus eventos.
        { provide: CARGAR_ALTCHA, useValue: () => Promise.resolve() },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaInscripcion);
    fixture.detectChanges();
    await refrescar();
    const widget = raiz().querySelector('altcha-widget') as HTMLElement & { reset?: () => void };
    widget.reset = () => reinicios++;
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const boton = () => raiz().querySelector<HTMLButtonElement>('button[type=submit]')!;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function escribir(nombre: string, valor: string): void {
    const input = raiz().querySelector<HTMLInputElement>(`input[formcontrolname=${nombre}]`)!;
    input.value = valor;
    input.dispatchEvent(new Event('input'));
  }

  function completar(): void {
    escribir('nombre', 'Ana');
    escribir('apellido', 'Pérez');
    escribir('email', ' ana@correo.com ');
    escribir('celular', '1155551234');
    escribir('fechaNacimiento', '1990-05-10');
  }

  /** Lo que hace el widget cuando termina de resolver el desafío. */
  async function resolverDesafio(payload = 'PAYLOAD'): Promise<void> {
    raiz()
      .querySelector('altcha-widget')!
      .dispatchEvent(new CustomEvent('statechange', { detail: { state: 'verified', payload } }));
    await refrescar();
  }

  async function enviar(): Promise<void> {
    boton().click();
    await refrescar();
  }

  it('sin resolver la verificación no se puede enviar, aunque los datos estén completos', async () => {
    completar();
    await refrescar();
    expect(boton().disabled).toBe(true);
    expect(texto()).toContain('marcá la verificación');
    await resolverDesafio();
    expect(boton().disabled).toBe(false);
  });

  it('manda los datos con la solución y el campo trampa vacío, y pide revisar el correo', async () => {
    completar();
    await resolverDesafio('SOLUCION-1');
    await enviar();

    const pedido = http.expectOne('/api/inscripcion/solicitud');
    expect(pedido.request.body).toEqual({
      nombre: 'Ana',
      apellido: 'Pérez',
      email: 'ana@correo.com',
      celular: '1155551234',
      fechaNacimiento: '1990-05-10',
      sitioWeb: '',
      altcha: 'SOLUCION-1',
    });
    pedido.flush(null, { status: 202, statusText: 'Accepted' });
    await refrescar();
    expect(texto()).toContain('Revisá tu correo');
    expect(texto()).toContain('ana@correo.com');
  });

  it('el campo trampa está fuera de la vista y del orden de tabulación', () => {
    const trampa = raiz().querySelector<HTMLInputElement>('input[formcontrolname=sitioWeb]')!;
    expect(trampa.closest('.trampa')!.getAttribute('aria-hidden')).toBe('true');
    expect(trampa.tabIndex).toBe(-1);
  });

  it('un error de datos se muestra con el nombre del campo y no pide otra verificación', async () => {
    completar();
    await resolverDesafio();
    await enviar();
    http
      .expectOne('/api/inscripcion/solicitud')
      .flush({ errores: ['celular: entre 6 y 20 dígitos'] }, { status: 400, statusText: 'Bad' });
    await refrescar();
    expect(texto()).toContain('Celular: entre 6 y 20 dígitos');
    expect(reinicios).toBe(0);
    expect(boton().disabled).toBe(false); // corrige y manda de nuevo con la misma solución
  });

  it('si la verificación venció o ya se usó, la reinicia y hay que volver a marcarla', async () => {
    completar();
    await resolverDesafio();
    await enviar();
    http
      .expectOne('/api/inscripcion/solicitud')
      .flush({ errores: ['altcha: no es válida o venció'] }, { status: 400, statusText: 'Bad' });
    await refrescar();
    expect(texto()).toContain('Verificación: no es válida o venció');
    expect(reinicios).toBe(1);
    expect(boton().disabled).toBe(true);
  });

  it('si la verificación vence antes de enviar, el botón se vuelve a deshabilitar', async () => {
    completar();
    await resolverDesafio();
    raiz()
      .querySelector('altcha-widget')!
      .dispatchEvent(new CustomEvent('statechange', { detail: { state: 'expired' } }));
    await refrescar();
    expect(boton().disabled).toBe(true);
  });

  it('con demasiados envíos desde la misma conexión, lo dice', async () => {
    completar();
    await resolverDesafio();
    await enviar();
    http
      .expectOne('/api/inscripcion/solicitud')
      .flush(
        { error: 'Demasiados pedidos desde esta conexión.' },
        { status: 429, statusText: 'Too Many' },
      );
    await refrescar();
    expect(texto()).toContain('Demasiados pedidos desde esta conexión.');
  });
});
