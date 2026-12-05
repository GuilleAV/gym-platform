import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaMiPerfil } from './pagina-mi-perfil';
import { FichaProfesor } from './profesores.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const YO: FichaProfesor = {
  usuarioId: 9,
  nombre: 'Juan Pérez',
  email: 'juan@gym.com',
  estadoCuenta: 'ACTIVO',
  celular: '1155550000',
  formacion: 'Profesorado',
  especialidades: 'Pilates',
  presentacion: null,
  visibleEnWeb: false,
  tieneFicha: true,
};

describe('PaginaMiPerfil (/mi-perfil)', () => {
  let fixture: ComponentFixture<PaginaMiPerfil>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaMiPerfil],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaMiPerfil);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/mi-perfil-profesor').flush(YO);
    await esperar();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('muestra su ficha y guarda los cambios (sin mandar ningún id)', async () => {
    expect(raiz().querySelector<HTMLInputElement>('input[name=especialidades]')!.value).toBe(
      'Pilates',
    );
    expect(raiz().textContent).toContain('No aparecés en la página web');
    const presentacion = raiz().querySelector<HTMLTextAreaElement>('textarea[name=presentacion]')!;
    presentacion.value = 'Hola, soy Juan';
    presentacion.dispatchEvent(new Event('input'));
    raiz().querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/mi-perfil-profesor' });
    expect(pedido.request.body).toEqual({
      celular: '1155550000',
      formacion: 'Profesorado',
      especialidades: 'Pilates',
      presentacion: 'Hola, soy Juan',
    });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/mi-perfil-profesor').flush({ ...YO, presentacion: 'Hola, soy Juan' });
    await esperar();
    fixture.detectChanges();
    expect(raiz().textContent).toContain('Perfil guardado');
  });
});
