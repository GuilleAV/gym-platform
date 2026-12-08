import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaKiosco } from './pagina-kiosco';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const TABLERO = {
  presentes: 3,
  tarjetas: [{ id: 41, alias: 'Lu G.', desdeMs: Date.UTC(2026, 11, 5, 12, 0) }],
};
const HOY = {
  sesionEnCurso: null,
  rutinas: [
    {
      id: 3,
      alumnoId: 7,
      alumno: 'Lucía',
      nombre: 'Fuerza',
      objetivo: null,
      estado: 'ACTIVA',
      borrador: null,
      versiones: [],
      publicada: {
        id: 11,
        numero: 1,
        estado: 'PUBLICADA',
        vigenteDesde: null,
        vigenteHasta: null,
        publicadaEn: null,
        dias: [{ id: 21, nombre: 'Día A', ejercicios: [] }],
      },
    },
  ],
};

describe('PaginaKiosco (/kiosco)', () => {
  let fixture: ComponentFixture<PaginaKiosco>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const boton = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => (b.textContent ?? '').includes(t))!;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  async function teclear(digitos: string): Promise<void> {
    for (const d of digitos) {
      Array.from(raiz().querySelectorAll('.teclas button'))
        .find((b) => b.textContent?.trim() === d)!
        .dispatchEvent(new Event('click'));
      fixture.detectChanges();
    }
    await esperar();
  }

  async function abrirConTerminal(): Promise<void> {
    http.expectOne('/api/kiosco/terminal').flush({ nombre: 'Tablet de la entrada' });
    await esperar();
    http.expectOne('/api/kiosco/tablero').flush(TABLERO);
    await refrescar();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaKiosco],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaKiosco);
    fixture.detectChanges();
    await esperar();
  });

  afterEach(() => {
    fixture.destroy();
    http.match('/api/kiosco/yo/cerrar').forEach((p) => p.flush(null));
    http.verify();
  });

  it('una tablet sin autorizar pide el código y, con uno válido, muestra el tablero', async () => {
    http
      .expectOne('/api/kiosco/terminal')
      .flush({ error: 'x', motivo: 'TERMINAL' }, { status: 401, statusText: 'No' });
    await refrescar();
    expect(texto()).toContain('Autorizar esta tablet');
    const codigo = raiz().querySelector<HTMLInputElement>('input[name=codigo]')!;
    codigo.value = 'ABCD2345';
    codigo.dispatchEvent(new Event('input'));
    await refrescar();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await esperar();
    const enrolar = http.expectOne({ method: 'POST', url: '/api/kiosco/enrolar' });
    expect(enrolar.request.body).toEqual({ codigo: 'ABCD2345' });
    enrolar.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    await abrirConTerminal();
    expect(texto()).toContain('3 personas entrenando');
    expect(texto()).toContain('Lu G.');
  });

  it('"Entré" pide DNI y PIN; un PIN incorrecto se puede reintentar', async () => {
    await abrirConTerminal();
    boton('Entré').click();
    await refrescar();
    await teclear('30111222');
    boton('Seguir').click();
    await refrescar();
    await teclear('999111');
    const mal = http.expectOne({ method: 'POST', url: '/api/kiosco/entrada' });
    expect(mal.request.body).toEqual({ dni: '30111222', pin: '999111' });
    mal.flush({ error: 'DNI o PIN incorrecto', motivo: 'PIN' }, { status: 401, statusText: 'No' });
    await refrescar();
    expect(texto()).toContain('DNI o PIN incorrecto');

    await teclear('482915');
    http.expectOne({ method: 'POST', url: '/api/kiosco/entrada' }).flush({ nombre: 'Lucía' });
    await esperar();
    http.expectOne('/api/kiosco/tablero').flush(TABLERO);
    await refrescar();
    expect(texto()).toContain('¡Hola, Lucía! Ya marcaste tu entrada');
    expect(raiz().querySelector('app-teclado-pin')).toBeNull();
  });

  it('si el gimnasio frena por deuda, el kiosco dice que pase por recepción', async () => {
    await abrirConTerminal();
    boton('Entré').click();
    await refrescar();
    await teclear('30111222');
    boton('Seguir').click();
    await refrescar();
    await teclear('482915');
    http
      .expectOne({ method: 'POST', url: '/api/kiosco/entrada' })
      .flush(
        { error: 'Tenés una cuota vencida. Pasá por recepción.', motivo: 'DEUDA' },
        { status: 403, statusText: 'Forbidden' },
      );
    await refrescar();
    expect(texto()).toContain('Pasá por recepción');
  });

  it('tocar una tarjeta pide solo el PIN y abre la rutina; al empezar muestra la sesión', async () => {
    await abrirConTerminal();
    boton('Lu G.').click();
    await refrescar();
    expect(texto()).not.toContain('Escribí tu DNI');
    await teclear('482915');
    const abrir = http.expectOne({ method: 'POST', url: '/api/kiosco/abrir' });
    expect(abrir.request.body).toEqual({ tarjeta: 41, pin: '482915' });
    abrir.flush({ nombre: 'Lucía', autorizacion: 'AUT', cierraSinUsoSegundos: 120 });
    await esperar();
    const hoy = http.expectOne('/api/kiosco/yo/hoy');
    expect(hoy.request.headers.get('X-Kiosco-Autorizacion')).toBe('AUT');
    hoy.flush(HOY);
    await refrescar();
    expect(texto()).toContain('Hola, Lucía');
    expect(texto()).toContain('Día A');

    boton('Empezar').click();
    await esperar();
    http.expectOne({ method: 'POST', url: '/api/kiosco/yo/sesiones' }).flush({ id: 8 });
    await refrescar();
    const sesion = http.expectOne('/api/kiosco/yo/sesiones/8');
    expect(sesion.request.headers.get('X-Kiosco-Autorizacion')).toBe('AUT');
    sesion.flush({
      id: 8,
      rutinaId: 3,
      rutina: 'Fuerza',
      numeroVersion: 1,
      fecha: '2026-12-05',
      estado: 'EN_CURSO',
      version: 0,
      plan: { id: 21, nombre: 'Día A', ejercicios: [] },
      series: [],
      laVezPasada: {},
    });
    await refrescar();
    expect(texto()).toContain('Fuerza · versión 1');

    boton('Cerrar').click();
    await esperar();
    http.expectOne({ method: 'POST', url: '/api/kiosco/yo/cerrar' }).flush(null);
    await esperar();
    http.expectOne('/api/kiosco/tablero').flush(TABLERO);
    await refrescar();
    expect(texto()).toContain('personas entrenando');
  });

  it('si el servidor cerró la autorización, vuelve al tablero', async () => {
    await abrirConTerminal();
    boton('Ver mi rutina').click();
    await refrescar();
    await teclear('28999888');
    boton('Seguir').click();
    await refrescar();
    await teclear('739164');
    http
      .expectOne({ method: 'POST', url: '/api/kiosco/abrir' })
      .flush({ nombre: 'Ana', autorizacion: 'AUT2' });
    await esperar();
    http
      .expectOne('/api/kiosco/yo/hoy')
      .flush({ error: 'Se cerró', motivo: 'AUTORIZACION' }, { status: 401, statusText: 'No' });
    await esperar();
    http.expectOne({ method: 'POST', url: '/api/kiosco/yo/cerrar' }).flush(null);
    await esperar();
    http.expectOne('/api/kiosco/tablero').flush(TABLERO);
    await refrescar();
    expect(texto()).toContain('Volvé a poner tu PIN');
  });
});
