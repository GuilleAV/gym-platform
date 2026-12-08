import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, input, output } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { DetalleAlumno } from './alumnos.service';
import { PaginaAlumno } from './pagina-alumno';
import { PlanDelAlumno } from '../planes/plan-del-alumno';
import { CuentaDelAlumno } from '../cobros/cuenta-del-alumno';

/** El plan del alumno se prueba aparte (plan-del-alumno.spec.ts): acá se reemplaza por uno vacío. */
@Component({ selector: 'app-plan-del-alumno', template: '' })
class PlanDelAlumnoFalso {
  readonly alumnoId = input.required<number>();
  readonly activo = input(true);
  readonly cambio = output<void>();
}

@Component({ selector: 'app-cuenta-del-alumno', template: '' })
class CuentaDelAlumnoFalsa {
  readonly alumnoId = input.required<number>();
  readonly version = input(0);
}

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const ANA: DetalleAlumno = {
  id: 7,
  nombre: 'Ana',
  apellido: 'Pérez',
  email: 'ana@x.com',
  celular: '1155550000',
  fechaNacimiento: '1990-05-10',
  esMenor: false,
  estado: 'ACTIVO',
  tieneCuenta: true,
  inscripcionId: 3,
  estadoInscripcion: 'APROBADA',
  ficha: {
    dni: '30123456',
    direccion: 'Calle 1',
    emergenciaNombre: 'Marta',
    emergenciaTelefono: '1155551111',
    objetivo: 'FUERZA',
    responsableNombre: null,
    responsableDni: null,
    responsableTelefono: null,
    responsableEmail: null,
    responsableVinculo: null,
  },
};

describe('PaginaAlumno (/alumnos/:id)', () => {
  let fixture: ComponentFixture<PaginaAlumno>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const boton = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => b.textContent?.includes(t))!;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaAlumno],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '7' }) } },
        },
      ],
    })
      .overrideComponent(PaginaAlumno, {
        remove: { imports: [PlanDelAlumno, CuentaDelAlumno] },
        add: { imports: [PlanDelAlumnoFalso, CuentaDelAlumnoFalsa] },
      })
      .compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaAlumno);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/alumnos/7').flush(ANA);
    await refrescar();
  });

  afterEach(() => http.verify());

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('carga la ficha en el formulario y guarda los cambios (los vacíos van como null)', async () => {
    expect(raiz().querySelector<HTMLInputElement>('input[formControlName=dni]')!.value).toBe(
      '30123456',
    );
    expect(raiz().textContent).not.toContain('Responsable');
    const direccion = raiz().querySelector<HTMLInputElement>('input[formControlName=direccion]')!;
    direccion.value = '';
    direccion.dispatchEvent(new Event('input'));
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/alumnos/7' });
    expect(pedido.request.body.nombre).toBe('Ana');
    expect(pedido.request.body.ficha.direccion).toBeNull();
    expect(pedido.request.body.ficha.objetivo).toBe('FUERZA');
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/alumnos/7').flush(ANA);
    await refrescar();
    expect(raiz().textContent).toContain('Cambios guardados');
  });

  it('da de baja con un motivo y después ofrece reactivar', async () => {
    const motivo = raiz().querySelector<HTMLInputElement>('input[name=motivoBaja]')!;
    motivo.value = 'Se mudó';
    motivo.dispatchEvent(new Event('input'));
    boton('Dar de baja').click();
    await esperar();
    const baja = http.expectOne({ method: 'POST', url: '/api/alumnos/7/baja' });
    expect(baja.request.body).toEqual({ motivo: 'Se mudó' });
    baja.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/alumnos/7').flush({ ...ANA, estado: 'INACTIVO' });
    await refrescar();
    expect(boton('Reactivar')).toBeTruthy();
  });

  it('muestra los errores del servidor con el nombre del campo', async () => {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne({ method: 'PUT', url: '/api/alumnos/7' })
      .flush({ errores: ['dni: formato inválido'] }, { status: 400, statusText: 'Bad Request' });
    await refrescar();
    expect(raiz().textContent).toContain('DNI');
  });

  it('la recepción carga el PIN del kiosco de quien no usa la app', async () => {
    const pin = raiz().querySelector<HTMLInputElement>('input[name=pinKiosco]')!;
    pin.value = '482915';
    pin.dispatchEvent(new Event('input'));
    await refrescar();
    boton('Guardar PIN').click();
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/alumnos/7/pin-kiosco' });
    expect(pedido.request.body).toEqual({ pin: '482915' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    expect(raiz().textContent).toContain('PIN del kiosco de Ana guardado');
  });
});
