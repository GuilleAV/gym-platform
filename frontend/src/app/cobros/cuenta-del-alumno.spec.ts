import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SesionService } from '../sesion/sesion.service';
import { Cuenta, Medio, Recibo } from './cobros.service';
import { CuentaDelAlumno } from './cuenta-del-alumno';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const medio = (codigo: string, nombre: string, extra: Partial<Medio> = {}): Medio => ({
  id: codigo.length,
  codigo,
  nombre,
  esEfectivo: false,
  pideReferencia: false,
  pideCupon: false,
  pideCuotas: false,
  recargoPorcentaje: 0,
  activo: true,
  ...extra,
});

const MEDIOS: Medio[] = [
  medio('EFECTIVO', 'Efectivo', { esEfectivo: true }),
  medio('TRANSFERENCIA', 'Transferencia bancaria', { pideReferencia: true }),
  medio('CREDITO', 'Tarjeta de crédito', {
    pideCupon: true,
    pideCuotas: true,
    recargoPorcentaje: 10,
  }),
  medio('CHEQUE', 'Cheque', { activo: false }),
];

const DEBE: Cuenta = {
  saldo: 30000,
  aPagarHoy: 33000,
  saldoAFavor: 0,
  cuotas: [
    {
      id: 5,
      periodo: '2026-11',
      concepto: 'Cuota noviembre 2026 · Libre',
      tipo: 'MENSUAL',
      montoBase: 30000,
      vence: '2026-11-10',
      saldo: 30000,
      recargoHoy: 3000,
      aPagarHoy: 33000,
      estado: 'VENCIDA',
    },
  ],
  movimientos: [
    {
      id: 1,
      fecha: '2026-11-01',
      tipo: 'CARGO_CUOTA',
      descripcion: 'Cuota noviembre 2026 · Libre',
      debe: 30000,
      haber: null,
      saldo: 30000,
      pagoId: null,
    },
  ],
  cobros: [],
};

const AL_DIA: Cuenta = {
  ...DEBE,
  saldo: 0,
  aPagarHoy: 0,
  cuotas: [{ ...DEBE.cuotas[0], saldo: 0, recargoHoy: 0, aPagarHoy: 0, estado: 'PAGADA' }],
  cobros: [
    {
      id: 9,
      fecha: '2026-12-07',
      medio: 'Transferencia bancaria',
      monto: 33000,
      referencia: 'OP-1',
      anulado: false,
      registradoPor: 'usuario:2',
    },
  ],
};

const RECIBO: Recibo = {
  pagoId: 9,
  fecha: '2026-12-07',
  alumno: 'Ana Pérez',
  medio: 'Transferencia bancaria',
  comprobante: 'OP-1',
  montoAplicado: 33000,
  recargoMedio: 0,
  total: 33000,
  lineas: [
    {
      descripcion: 'Recargo por pago fuera de término · Cuota noviembre 2026 · Libre',
      importe: 3000,
    },
    {
      descripcion: 'Pago en transferencia bancaria · Cuota noviembre 2026 · Libre',
      importe: -33000,
    },
  ],
  saldoDespues: 0,
  anulado: false,
  registradoPor: 'usuario:2',
};

describe('CuentaDelAlumno (cuenta corriente y cobro en la ficha)', () => {
  let fixture: ComponentFixture<CuentaDelAlumno>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const boton = (contiene: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => b.textContent?.includes(contiene))!;
  const refrescar = async () => {
    await esperar();
    fixture.detectChanges();
  };
  const escribir = (nombre: string, valor: string) => {
    const campo = raiz().querySelector<HTMLInputElement>(`[name=${nombre}]`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo.tagName === 'SELECT' ? 'change' : 'input'));
    fixture.detectChanges();
  };
  const enviarCobro = () =>
    raiz().querySelector('form[aria-label=Cobrar]')!.dispatchEvent(new Event('submit'));

  async function crear(cuenta: Cuenta, roles: string[] = ['RECEPCION']): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [CuentaDelAlumno],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SesionService).usuario.set({
      email: 'r@x.com',
      nombre: 'R',
      gimnasio: 'g',
      roles,
    });
    fixture = TestBed.createComponent(CuentaDelAlumno);
    fixture.componentRef.setInput('alumnoId', 7);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/alumnos/7/cuenta').flush(cuenta);
    http.expectOne('/api/cobros/medios').flush(MEDIOS);
    if (roles.includes('ADMINISTRADOR')) {
      http.expectOne('/api/alumnos/7/bonificaciones').flush([]);
    }
    await refrescar();
  }

  afterEach(() => http.verify());

  it('muestra lo que debe, el recargo de hoy y sugiere el monto total', async () => {
    await crear(DEBE);
    expect(texto()).toMatch(/Debe \$\s?30\.000/);
    expect(texto()).toContain('Vencida');
    expect(texto()).toMatch(/incluye \$\s?3\.000 de recargo/);
    expect(raiz().querySelector<HTMLInputElement>('[name=monto]')!.value).toBe('33000');
    // Solo los medios habilitados.
    expect(raiz().querySelector('option[value=CHEQUE]')).toBeNull();
  });

  it('cobra por transferencia con su número de operación y muestra el recibo', async () => {
    await crear(DEBE);
    escribir('medio', 'TRANSFERENCIA');
    expect(raiz().querySelector('[name=referencia]')).not.toBeNull();
    escribir('referencia', 'OP-1');
    enviarCobro();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/alumnos/7/cobros' });
    expect(pedido.request.body).toEqual(
      jasmineLike({
        medio: 'TRANSFERENCIA',
        monto: 33000,
        referencia: 'OP-1',
        lote: null,
        cupon: null,
        cuotasTarjeta: null,
      }),
    );
    expect(pedido.request.body.claveIdempotencia).toMatch(/^[0-9a-f-]{36}$/);
    pedido.flush(RECIBO, { status: 201, statusText: 'Created' });
    await esperar();
    http.expectOne('/api/alumnos/7/cuenta').flush(AL_DIA);
    await refrescar();
    expect(texto()).toMatch(/Listo: se cobraron \$\s?33\.000/);
    expect(texto()).toContain('Recibo n.° 9');
    expect(texto()).toContain('Recargo por pago fuera de término');
    expect(texto()).toContain('Al día');
  });

  it('si el cobro falla, reintentar manda la misma clave (no se cobra dos veces)', async () => {
    await crear(DEBE);
    enviarCobro();
    await esperar();
    const primero = http.expectOne({ method: 'POST', url: '/api/alumnos/7/cobros' });
    const clave = primero.request.body.claveIdempotencia;
    primero.flush(
      { errores: ['medio: abrí tu caja antes de cobrar en efectivo'] },
      { status: 409, statusText: 'Conflict' },
    );
    await refrescar();
    expect(raiz().querySelector('[role=alert]')!.textContent).toContain(
      'Abrí tu caja antes de cobrar en efectivo',
    );
    enviarCobro();
    await esperar();
    const segundo = http.expectOne({ method: 'POST', url: '/api/alumnos/7/cobros' });
    expect(segundo.request.body.claveIdempotencia).toBe(clave);
    segundo.flush({ errores: ['x: y'] }, { status: 409, statusText: 'Conflict' });
    await refrescar();
  });

  it('con crédito pide lote, cupón y cuotas, y avisa el recargo del medio', async () => {
    await crear(DEBE);
    escribir('medio', 'CREDITO');
    expect(raiz().querySelector('[name=lote]')).not.toBeNull();
    expect(raiz().querySelector('[name=cuotasTarjeta]')).not.toBeNull();
    expect(texto()).toMatch(/10 % de recargo: se cobran \$\s?36\.300/);
  });

  it('la recepción no ve anular ni bonificar', async () => {
    await crear(AL_DIA);
    expect(boton('Anular')).toBeUndefined();
    expect(texto()).not.toContain('Bonificar un mes');
  });

  it('el administrador anula un cobro con motivo, en dos pasos', async () => {
    await crear(AL_DIA, ['ADMINISTRADOR']);
    boton('Anular').click();
    await refrescar();
    escribir('motivoAnulacion', 'Se cargó dos veces');
    boton('Confirmar anulación').click();
    await esperar();
    const pedido = http.expectOne({ method: 'POST', url: '/api/alumnos/7/pagos/9/anular' });
    expect(pedido.request.body).toEqual({ motivo: 'Se cargó dos veces' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/alumnos/7/cuenta').flush(DEBE);
    http.expectOne('/api/alumnos/7/bonificaciones').flush([]);
    await refrescar();
    expect(texto()).toContain('El cobro quedó anulado');
  });

  it('registrar la entrada avisa si debe una cuota vencida', async () => {
    await crear(DEBE);
    boton('Registrar entrada').click();
    await esperar();
    http
      .expectOne({ method: 'POST', url: '/api/alumnos/7/asistencia' })
      .flush({ debeVencida: true });
    await refrescar();
    expect(texto()).toContain('Ojo: debe una cuota vencida');
  });
});

/** toEqual con los campos indicados (ignora la clave, que es aleatoria). */
function jasmineLike(esperado: Record<string, unknown>) {
  return expect.objectContaining(esperado);
}
