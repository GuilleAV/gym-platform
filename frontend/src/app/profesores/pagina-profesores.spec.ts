import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaProfesores } from './pagina-profesores';
import { FichaProfesor, Postulacion } from './profesores.service';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const POSTULACION: Postulacion = {
  id: 4,
  nombre: 'Marta',
  apellido: 'Gómez',
  email: 'marta@web.com',
  celular: '1155551234',
  formacion: 'Profesorado de Educación Física',
  especialidades: 'Funcional',
  presentacion: null,
  confirmadaMs: 1,
};
const JUAN: FichaProfesor = {
  usuarioId: 9,
  nombre: 'Juan Pérez',
  email: 'juan@gym.com',
  estadoCuenta: 'ACTIVO',
  celular: null,
  formacion: null,
  especialidades: null,
  presentacion: null,
  visibleEnWeb: false,
  tieneFicha: false,
};

describe('PaginaProfesores (/profesores)', () => {
  let fixture: ComponentFixture<PaginaProfesores>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaProfesores],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaProfesores);
    fixture.detectChanges();
    await esperar();
    responderListas([POSTULACION], [JUAN]);
    await refrescar();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const boton = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => (b.textContent ?? '').includes(t))!;

  function responderListas(postulaciones: Postulacion[], profesores: FichaProfesor[]): void {
    http.expectOne('/api/profesores/postulaciones').flush(postulaciones);
    http.expectOne('/api/profesores').flush(profesores);
  }

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('muestra las postulaciones y los profesores (aunque no tengan ficha)', () => {
    expect(raiz().textContent).toContain('Gómez, Marta');
    expect(raiz().textContent).toContain('Profesorado de Educación Física');
    expect(raiz().textContent).toContain('Juan Pérez');
    expect(boton('Completar ficha')).toBeTruthy();
  });

  it('aprueba una postulación y recarga', async () => {
    boton('Aprobar e invitar').click();
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/profesores/postulaciones/4/aprobar' })
      .flush({ usuarioId: 10 });
    await esperar();
    responderListas([], [JUAN]);
    await refrescar();
    expect(raiz().textContent).toContain('le mandamos a marta@web.com');
  });

  it('rechaza con un motivo interno', async () => {
    const motivo = raiz().querySelector<HTMLInputElement>('input[name=motivo4]')!;
    motivo.value = 'Sin experiencia';
    motivo.dispatchEvent(new Event('input'));
    boton('Rechazar').click();
    await esperar();
    const pedido = http.expectOne({
      method: 'POST',
      url: '/api/profesores/postulaciones/4/rechazar',
    });
    expect(pedido.request.body).toEqual({ motivo: 'Sin experiencia' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    responderListas([], [JUAN]);
    await refrescar();
    expect(raiz().textContent).toContain('No hay postulaciones pendientes');
  });

  it('muestra al profesor en la web y edita su ficha', async () => {
    raiz().querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    await esperar();
    const visible = http.expectOne({ method: 'PUT', url: '/api/profesores/9/visible' });
    expect(visible.request.body).toEqual({ visible: true });
    visible.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    responderListas([], [{ ...JUAN, visibleEnWeb: true }]);
    await refrescar();

    boton('Completar ficha').click();
    await refrescar();
    const esp = raiz().querySelector<HTMLInputElement>('input[name=especialidades]')!;
    esp.value = 'Pilates';
    esp.dispatchEvent(new Event('input'));
    boton('Guardar').click();
    await esperar();
    const guardar = http.expectOne({ method: 'PUT', url: '/api/profesores/9' });
    expect(guardar.request.body.especialidades).toBe('Pilates');
    guardar.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    responderListas([], [{ ...JUAN, especialidades: 'Pilates', tieneFicha: true }]);
    await refrescar();
    expect(raiz().textContent).toContain('Ficha guardada');
  });
});
