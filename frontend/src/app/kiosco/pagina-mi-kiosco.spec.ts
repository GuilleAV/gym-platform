import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaMiKiosco } from './pagina-mi-kiosco';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('PaginaMiKiosco (/mi-kiosco)', () => {
  let fixture: ComponentFixture<PaginaMiKiosco>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const escribir = (nombre: string, valor: string) => {
    const campo = raiz().querySelector<HTMLInputElement>(`input[name=${nombre}]`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaMiKiosco],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaMiKiosco);
    fixture.detectChanges();
    await esperar();
    http
      .expectOne('/api/mi-kiosco')
      .flush({ tienePin: false, alias: null, visible: false, aliasSugerido: 'Lucía G.' });
    await esperar();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('sugiere el alias y por defecto NO aparece en el tablero', () => {
    expect(raiz().querySelector<HTMLInputElement>('input[name=alias]')!.value).toBe('Lucía G.');
    expect(raiz().querySelector<HTMLInputElement>('input[name=visible]')!.checked).toBe(false);
  });

  it('avisa si los dos PIN no coinciden, sin mandar nada', async () => {
    escribir('pin', '482915');
    escribir('pin2', '482916');
    fixture.detectChanges();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('no coinciden');
  });

  it('guarda el PIN, el alias y el consentimiento', async () => {
    escribir('pin', '482915');
    escribir('pin2', '482915');
    raiz().querySelector<HTMLInputElement>('input[name=visible]')!.click();
    fixture.detectChanges();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/mi-kiosco' });
    expect(pedido.request.body).toEqual({ pin: '482915', alias: 'Lucía G.', visible: true });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('Guardado');
  });

  it('muestra el motivo si el PIN es fácil', async () => {
    escribir('pin', '123456');
    escribir('pin2', '123456');
    fixture.detectChanges();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne({ method: 'PUT', url: '/api/mi-kiosco' })
      .flush(
        { errores: ['pin: es muy fácil de adivinar'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('PIN: es muy fácil de adivinar');
  });
});
