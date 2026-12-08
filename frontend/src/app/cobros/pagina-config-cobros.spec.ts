import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Medio, ParametrosCobro } from './cobros.service';
import { PaginaConfigCobros } from './pagina-config-cobros';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const PARAMETROS: ParametrosCobro = {
  diaGeneracion: 1,
  diaVencimiento: 10,
  recargoTramos: [{ dia: 11, tipo: 'PORCENTAJE', valor: 10 }],
  diaCorteIngresoTardio: 20,
  bloquearPorDeuda: false,
  diasTolerancia: 5,
};

const CREDITO: Medio = {
  id: 5,
  codigo: 'CREDITO',
  nombre: 'Tarjeta de crédito',
  esEfectivo: false,
  pideReferencia: false,
  pideCupon: true,
  pideCuotas: true,
  recargoPorcentaje: 0,
  activo: true,
};

describe('PaginaConfigCobros (/cobros)', () => {
  let fixture: ComponentFixture<PaginaConfigCobros>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const boton = (contiene: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => b.textContent?.includes(contiene))!;
  const refrescar = async () => {
    await esperar();
    fixture.detectChanges();
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaConfigCobros],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaConfigCobros);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/cobros/configuracion').flush(PARAMETROS);
    http.expectOne('/api/cobros/medios').flush([CREDITO]);
    await refrescar();
  });

  afterEach(() => http.verify());

  it('agrega un segundo tramo de recargo, prende el bloqueo y guarda todo junto', async () => {
    boton('Agregar tramo').click();
    await refrescar();
    const bloquear = raiz().querySelector<HTMLInputElement>('input[name=bloquear]')!;
    bloquear.checked = true;
    bloquear.dispatchEvent(new Event('change'));
    await refrescar();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/cobros/configuracion' });
    expect(pedido.request.body.recargoTramos).toEqual([
      { dia: 11, tipo: 'PORCENTAJE', valor: 10 },
      { dia: 16, tipo: 'PORCENTAJE', valor: 10 },
    ]);
    expect(pedido.request.body.bloquearPorDeuda).toBe(true);
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    expect(texto()).toContain('se guardaron los parámetros');
  });

  it('muestra el motivo si el backend rechaza la configuración', async () => {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne({ method: 'PUT', url: '/api/cobros/configuracion' })
      .flush(
        { errores: ['recargoTramos: el recargo empieza después del vencimiento (día 10)'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await refrescar();
    expect(raiz().querySelector('[role=alert]')!.textContent).toContain(
      'El recargo empieza después del vencimiento',
    );
  });

  it('le pone recargo al crédito', async () => {
    const recargo = raiz().querySelector<HTMLInputElement>('input[name=recargoCREDITO]')!;
    recargo.value = '10';
    recargo.dispatchEvent(new Event('change'));
    await esperar();
    const pedido = http.expectOne({ method: 'PUT', url: '/api/cobros/medios/5' });
    expect(pedido.request.body).toEqual({ activo: true, recargoPorcentaje: 10 });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/cobros/medios').flush([{ ...CREDITO, recargoPorcentaje: 10 }]);
    await refrescar();
    expect(texto()).toContain('Tarjeta de crédito actualizado');
  });

  it('genera las cuotas del mes a pedido', async () => {
    boton('Generar cuotas ahora').click();
    await esperar();
    http.expectOne({ method: 'POST', url: '/api/cobros/generar-cuotas' }).flush({ creadas: 12 });
    await refrescar();
    expect(texto()).toContain('se generaron 12 cuotas');
  });
});
