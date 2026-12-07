import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaPlanes } from './pagina-planes';
import { DetallePlan, Plan } from './planes.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const LIBRE: Plan = {
  id: 1,
  nombre: 'Libre',
  descripcion: 'Musculación todos los días',
  tipo: 'MENSUAL',
  clases: null,
  vigenciaDias: null,
  activo: true,
  precioActual: 30000,
  proximoPrecio: {
    id: 11,
    precio: 33000,
    vigenteDesde: '2027-03-01',
    vigente: false,
    cancelable: true,
  },
};

const PAQUETE: Plan = {
  id: 2,
  nombre: 'Personalizado 8',
  descripcion: null,
  tipo: 'PAQUETE',
  clases: 8,
  vigenciaDias: 45,
  activo: true,
  precioActual: 48000,
  proximoPrecio: null,
};

const DETALLE_LIBRE: DetallePlan = {
  plan: LIBRE,
  precios: [
    { id: 11, precio: 33000, vigenteDesde: '2027-03-01', vigente: false, cancelable: true },
    { id: 10, precio: 30000, vigenteDesde: '2027-01-01', vigente: true, cancelable: false },
  ],
};

describe('PaginaPlanes (/planes)', () => {
  let fixture: ComponentFixture<PaginaPlanes>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const boton = (contiene: string, dentro: ParentNode = raiz()) =>
    Array.from(dentro.querySelectorAll('button')).find((b) => b.textContent?.includes(contiene))!;
  const escribir = (nombre: string, valor: string) => {
    const campo = raiz().querySelector<HTMLInputElement>(`input[name=${nombre}]`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  };
  const listar = (planes: Plan[], inactivos = false) =>
    http.expectOne(`/api/planes?incluirInactivos=${inactivos}`).flush(planes);
  const refrescar = async () => {
    await esperar();
    fixture.detectChanges();
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaPlanes],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaPlanes);
    fixture.detectChanges();
    await esperar();
    listar([LIBRE, PAQUETE]);
    await refrescar();
  });

  afterEach(() => http.verify());

  it('muestra cada plan con su precio de hoy y el aumento programado', () => {
    expect(texto()).toContain('Libre');
    expect(texto()).toContain('Mensual');
    expect(texto()).toMatch(/\$\s?30\.000/);
    expect(texto()).toMatch(/Desde el 01\/03\/2027: \$\s?33\.000/);
    expect(texto()).toContain('8 clases · 45 días');
  });

  it('crea un paquete con el monto escrito a la argentina', async () => {
    boton('Nuevo plan').click();
    fixture.detectChanges();
    raiz()
      .querySelector<HTMLInputElement>('input[value=PAQUETE]')!
      .dispatchEvent(new Event('change'));
    fixture.detectChanges();
    escribir('nombre', 'Personalizado 12');
    escribir('clases', '12');
    escribir('vigenciaDias', '60');
    escribir('precio', '60.000,50');
    escribir('vigenteDesde', '2027-01-10');
    raiz().querySelector('form[aria-label="Nuevo plan"]')!.dispatchEvent(new Event('submit'));
    await esperar();

    const alta = http.expectOne({ method: 'POST', url: '/api/planes' });
    expect(alta.request.body).toEqual({
      nombre: 'Personalizado 12',
      descripcion: null,
      tipo: 'PAQUETE',
      clases: 12,
      vigenciaDias: 60,
      precio: 60000.5,
      vigenteDesde: '2027-01-10',
    });
    alta.flush({ id: 3 }, { status: 201, statusText: 'Created' });
    await esperar();
    listar([LIBRE, PAQUETE]);
    await refrescar();
    expect(texto()).toContain('Listo: se creó "Personalizado 12"');
    expect(raiz().querySelector('form[aria-label="Nuevo plan"]')).toBeNull();
  });

  it('muestra cada error del backend al lado de su campo', async () => {
    boton('Nuevo plan').click();
    fixture.detectChanges();
    escribir('nombre', 'Libre');
    escribir('precio', '100');
    raiz().querySelector('form[aria-label="Nuevo plan"]')!.dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/planes' })
      .flush(
        { errores: ['vigenteDesde: no puede ser anterior a hoy'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await refrescar();
    const error = raiz().querySelector('#error-desde')!;
    expect(error.textContent).toContain('no puede ser anterior a hoy');
    expect(raiz().querySelector('input[name=vigenteDesde]')!.getAttribute('aria-describedby')).toBe(
      'error-desde',
    );
  });

  it('no manda un precio que no es un número', async () => {
    boton('Nuevo plan').click();
    fixture.detectChanges();
    escribir('nombre', 'X');
    escribir('precio', 'treinta mil');
    raiz().querySelector('form[aria-label="Nuevo plan"]')!.dispatchEvent(new Event('submit'));
    await refrescar();
    expect(raiz().querySelector('#error-precio')!.textContent).toContain('escribí un número');
    // http.verify() en afterEach confirma que no salió ningún pedido.
  });

  it('un nombre repetido muestra el conflicto', async () => {
    boton('Nuevo plan').click();
    fixture.detectChanges();
    escribir('nombre', 'libre');
    escribir('precio', '1000');
    raiz().querySelector('form[aria-label="Nuevo plan"]')!.dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/planes' })
      .flush(
        { errores: ['nombre: ya hay un plan activo con ese nombre'] },
        { status: 409, statusText: 'Conflict' },
      );
    await refrescar();
    expect(raiz().querySelector('#error-nombre')!.textContent).toContain('ya hay un plan activo');
  });

  it('abre el historial, programa un aumento y cancela uno con dos clics', async () => {
    boton('Precios').click();
    await esperar();
    http.expectOne('/api/planes/1').flush(DETALLE_LIBRE);
    await refrescar();
    expect(texto()).toContain('Rige hoy');
    expect(texto()).toContain('Programado');

    escribir('nuevoPrecio', '36.000');
    escribir('nuevoDesde', '2027-06-01');
    raiz()
      .querySelector('form[aria-label="Programar un precio nuevo"]')!
      .dispatchEvent(new Event('submit'));
    await esperar();
    const programar = http.expectOne({ method: 'POST', url: '/api/planes/1/precios' });
    expect(programar.request.body).toEqual({ precio: 36000, vigenteDesde: '2027-06-01' });
    programar.flush({ id: 12 }, { status: 201, statusText: 'Created' });
    await esperar();
    listar([LIBRE, PAQUETE]);
    await esperar();
    http.expectOne('/api/planes/1').flush(DETALLE_LIBRE);
    await refrescar();
    expect(texto()).toMatch(/Listo: \$\s?36\.000 desde el 01\/06\/2027/);

    // Primer clic: solo pide confirmar. No sale ningún pedido.
    boton('Cancelar aumento').click();
    await refrescar();
    expect(texto()).toContain('¿Seguro? Tocá de nuevo');
    boton('¿Seguro? Tocá de nuevo').click();
    await esperar();
    http.expectOne({ method: 'DELETE', url: '/api/planes/1/precios/11' }).flush(null, {
      status: 204,
      statusText: 'No Content',
    });
    await esperar();
    listar([LIBRE, PAQUETE]);
    await esperar();
    http.expectOne('/api/planes/1').flush({ plan: LIBRE, precios: [DETALLE_LIBRE.precios[1]] });
    await refrescar();
    expect(texto()).toContain('se canceló el aumento');
  });

  it('desactivar pide confirmar con un segundo clic', async () => {
    const articulo = raiz().querySelector('article[aria-label="Personalizado 8"]')!;
    boton('Desactivar', articulo).click();
    await refrescar();
    boton('¿Seguro?', articulo).click();
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/planes/2/activo' });
    expect(pedido.request.body).toEqual({ activo: false });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    listar([LIBRE]);
    await refrescar();
    expect(texto()).toContain('quedó desactivado');
  });

  it('los desactivados se ven solo si se pide', async () => {
    raiz()
      .querySelector<HTMLInputElement>('input[name=verInactivos]')!
      .dispatchEvent(new Event('change'));
    await esperar();
    listar([LIBRE, { ...PAQUETE, activo: false }], true);
    await refrescar();
    expect(texto()).toContain('Desactivado');
    expect(boton('Activar')).toBeTruthy();
  });

  it('edita nombre y descripción', async () => {
    boton('Editar').click();
    fixture.detectChanges();
    escribir('editarNombre', 'Libre total');
    raiz().querySelector('form[aria-label="Editar plan"]')!.dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/planes/1' });
    expect(pedido.request.body).toEqual({
      nombre: 'Libre total',
      descripcion: 'Musculación todos los días',
    });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    listar([{ ...LIBRE, nombre: 'Libre total' }, PAQUETE]);
    await refrescar();
    expect(texto()).toContain('Libre total');
  });
});
