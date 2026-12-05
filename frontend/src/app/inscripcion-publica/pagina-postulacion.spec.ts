import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CARGAR_ALTCHA } from './campo-antirrobots';
import { PaginaPostulacion } from './pagina-postulacion';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

describe('PaginaPostulacion (/postulacion)', () => {
  let fixture: ComponentFixture<PaginaPostulacion>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaPostulacion],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        // No carga el widget real (resuelve una prueba de trabajo): el test simula su evento.
        { provide: CARGAR_ALTCHA, useValue: () => Promise.resolve() },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaPostulacion);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;

  function escribir(selector: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  }

  it('envía la postulación con la solución antirrobots y muestra "revisá tu correo"', async () => {
    escribir('[formControlName=nombre]', 'Marta');
    escribir('[formControlName=apellido]', 'Gómez');
    escribir('[formControlName=email]', ' marta@web.com ');
    escribir('[formControlName=celular]', '1155551234');
    escribir('[formControlName=formacion]', 'Profesorado');
    escribir('[formControlName=especialidades]', 'Funcional');
    await esperar();
    raiz()
      .querySelector('altcha-widget')!
      .dispatchEvent(
        new CustomEvent('statechange', { detail: { state: 'verified', payload: 'SOLUCION' } }),
      );
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();

    raiz().querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/postulacion' });
    expect(pedido.request.body).toEqual({
      nombre: 'Marta',
      apellido: 'Gómez',
      email: 'marta@web.com',
      celular: '1155551234',
      formacion: 'Profesorado',
      especialidades: 'Funcional',
      presentacion: '',
      sitioWeb: '',
      altcha: 'SOLUCION',
    });
    pedido.flush(null, { status: 202, statusText: 'Accepted' });
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('Revisá tu correo');
  });
});
