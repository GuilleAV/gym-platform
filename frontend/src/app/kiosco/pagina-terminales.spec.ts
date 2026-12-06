import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaTerminales } from './pagina-terminales';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('PaginaTerminales (/kiosco/terminales)', () => {
  let fixture: ComponentFixture<PaginaTerminales>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaTerminales],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaTerminales);
    fixture.detectChanges();
    await esperar();
    http
      .expectOne('/api/kiosco/terminales')
      .flush([{ id: 1, nombre: 'Tablet vieja', estado: 'ACTIVA', ultimoUsoMs: null, creadaMs: 1 }]);
    await esperar();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('crea una tablet y muestra el código de un solo uso', async () => {
    const nombre = raiz().querySelector<HTMLInputElement>('input[name=nombre]')!;
    nombre.value = 'Tablet de la entrada';
    nombre.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    const crear = http.expectOne({ method: 'POST', url: '/api/kiosco/terminales' });
    expect(crear.request.body).toEqual({ nombre: 'Tablet de la entrada' });
    crear.flush({ id: 2, codigo: 'ABCD2345', venceMs: Date.now() + 600000 });
    await esperar();
    http.expectOne('/api/kiosco/terminales').flush([]);
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('ABCD-2345');
  });

  it('revoca una tablet', async () => {
    Array.from(raiz().querySelectorAll('button'))
      .find((b) => b.textContent?.includes('Revocar'))!
      .click();
    await esperar();
    http.expectOne({ method: 'POST', url: '/api/kiosco/terminales/1/revocar' }).flush(null);
    await esperar();
    http
      .expectOne('/api/kiosco/terminales')
      .flush([
        { id: 1, nombre: 'Tablet vieja', estado: 'REVOCADA', ultimoUsoMs: null, creadaMs: 1 },
      ]);
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('Tablet vieja quedó revocada');
    expect(raiz().textContent).toContain('Revocada');
  });
});
