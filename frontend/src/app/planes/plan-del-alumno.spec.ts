import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PlanDelAlumno } from './plan-del-alumno';
import { Membresia, Plan } from './planes.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const plan = (
  id: number,
  nombre: string,
  tipo: 'MENSUAL' | 'PAQUETE',
  precio: number | null,
): Plan => ({
  id,
  nombre,
  descripcion: null,
  tipo,
  clases: tipo === 'PAQUETE' ? 8 : null,
  vigenciaDias: tipo === 'PAQUETE' ? 30 : null,
  activo: true,
  precioActual: precio,
  proximoPrecio: null,
});

const PLANES = [
  plan(1, 'Libre', 'MENSUAL', 30000),
  plan(2, 'Funcional', 'MENSUAL', 35000),
  plan(3, 'Personalizado 8', 'PAQUETE', 48000),
  plan(4, 'Nuevo', 'MENSUAL', null),
];

const LIBRE_VIGENTE: Membresia = {
  id: 20,
  planId: 1,
  planNombre: 'Libre',
  tipo: 'MENSUAL',
  clases: null,
  desde: '2026-12-01',
  vence: null,
  hasta: null,
  estado: 'VIGENTE',
  motivoFin: null,
};

const VIEJA: Membresia = {
  ...LIBRE_VIGENTE,
  id: 10,
  planNombre: 'Pilates',
  desde: '2026-06-01',
  hasta: '2026-08-31',
  estado: 'TERMINADA',
  motivoFin: 'Cambio a Libre',
};

describe('PlanDelAlumno (en la ficha del alumno)', () => {
  let fixture: ComponentFixture<PlanDelAlumno>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const boton = (contiene: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => b.textContent?.includes(contiene))!;
  const refrescar = async () => {
    await esperar();
    fixture.detectChanges();
  };
  const responderCarga = async (membresias: Membresia[]) => {
    http.expectOne('/api/alumnos/7/membresias').flush(membresias);
    http.expectOne('/api/planes?incluirInactivos=false').flush(PLANES);
    await refrescar();
  };
  const elegir = (planId: string) => {
    const select = raiz().querySelector<HTMLSelectElement>('select[name=plan]')!;
    select.value = planId;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  };
  const enviar = () =>
    raiz().querySelector('form[aria-label="Asignar plan"]')!.dispatchEvent(new Event('submit'));

  async function crear(membresias: Membresia[], activo = true): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PlanDelAlumno],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PlanDelAlumno);
    fixture.componentRef.setInput('alumnoId', 7);
    fixture.componentRef.setInput('activo', activo);
    fixture.detectChanges();
    await esperar();
    await responderCarga(membresias);
  }

  afterEach(() => http.verify());

  it('sin plan, ofrece asignar uno y no deja elegir planes sin precio', async () => {
    await crear([]);
    expect(texto()).toContain('No tiene ningún plan');
    const nuevo = raiz().querySelector<HTMLOptionElement>('option[value="4"]')!;
    expect(nuevo.disabled).toBe(true);
    expect(nuevo.textContent).toContain('todavía sin precio');

    elegir('1');
    expect(boton('Asignar')).toBeTruthy();
    enviar();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/alumnos/7/membresias' });
    expect(pedido.request.body.planId).toBe(1);
    expect(pedido.request.body.desde).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    pedido.flush({ id: 21 }, { status: 201, statusText: 'Created' });
    await esperar();
    await responderCarga([LIBRE_VIGENTE]);
    expect(texto()).toContain('Listo: se asignó "Libre"');
    expect(texto()).toContain('Vigente');
  });

  it('con un mensual, elegir otro mensual se convierte en cambio de plan', async () => {
    await crear([LIBRE_VIGENTE, VIEJA]);
    elegir('2');
    expect(boton('Cambiar de plan')).toBeTruthy();
    expect(texto()).toContain('"Libre" termina el día anterior');
    enviar();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/alumnos/7/membresias/cambio' });
    expect(pedido.request.body.planId).toBe(2);
    pedido.flush({ id: 22 }, { status: 201, statusText: 'Created' });
    await esperar();
    await responderCarga([LIBRE_VIGENTE]);
    expect(texto()).toContain('Listo: pasa a "Funcional"');
  });

  it('un paquete siempre se suma, aunque tenga mensual', async () => {
    await crear([LIBRE_VIGENTE]);
    elegir('3');
    expect(boton('Asignar')).toBeTruthy();
    enviar();
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/alumnos/7/membresias' })
      .flush({ id: 23 }, { status: 201, statusText: 'Created' });
    await esperar();
    await responderCarga([LIBRE_VIGENTE]);
  });

  it('muestra el motivo del backend sin el nombre técnico del campo', async () => {
    await crear([]);
    elegir('1');
    enviar();
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/alumnos/7/membresias' })
      .flush(
        { errores: ['desde: el plan todavía no tiene precio en esa fecha'] },
        { status: 409, statusText: 'Conflict' },
      );
    await esperar();
    await responderCarga([]);
    const alerta = raiz().querySelector('[role=alert]')!;
    expect(alerta.textContent).toContain('el plan todavía no tiene precio');
    expect(alerta.textContent).not.toContain('desde:');
  });

  it('terminar pide un segundo clic', async () => {
    await crear([LIBRE_VIGENTE]);
    boton('Terminar hoy').click();
    await refrescar();
    boton('¿Seguro? Tocá de nuevo').click();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/alumnos/7/membresias/20/terminar' });
    expect(pedido.request.body).toEqual({ motivo: null });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    await responderCarga([{ ...LIBRE_VIGENTE, estado: 'TERMINADA', hasta: '2026-12-07' }]);
    expect(texto()).toContain('"Libre" termina hoy');
    expect(texto()).toContain('Planes anteriores (1)');
  });

  it('lo terminado va a "Planes anteriores"', async () => {
    await crear([LIBRE_VIGENTE, VIEJA]);
    expect(texto()).toContain('Planes anteriores (1)');
    expect(texto()).toContain('Cambio a Libre');
  });

  it('a un alumno dado de baja no se le asigna nada', async () => {
    await crear([], false);
    expect(raiz().querySelector('form[aria-label="Asignar plan"]')).toBeNull();
    expect(texto()).toContain('reactivalo para asignarle un plan');
  });
});
