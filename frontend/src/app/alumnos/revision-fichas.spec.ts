import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { RevisionFichas } from './revision-fichas';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const EN_REVISION = [
  {
    id: 3,
    nombre: 'Ana',
    apellido: 'Pérez',
    email: 'ana@x.com',
    celular: '1155550000',
    estado: 'EN_REVISION',
    origen: 'MOSTRADOR',
    creadaEn: '2026-12-05T10:00:00Z',
  },
];

describe('RevisionFichas', () => {
  let fixture: ComponentFixture<RevisionFichas>;
  let http: HttpTestingController;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const boton = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).find((b) => b.textContent?.trim() === t)!;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RevisionFichas],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RevisionFichas);
    fixture.detectChanges();
    await esperar();
  });

  afterEach(() => http.verify());

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function responderLista(lista: unknown[]): void {
    http
      .expectOne((r) => r.url === '/api/inscripciones' && r.params.get('estado') === 'EN_REVISION')
      .flush(lista);
  }

  async function abrirFicha(): Promise<void> {
    responderLista(EN_REVISION);
    await refrescar();
    boton('Revisar').click();
    await esperar();
    http.expectOne('/api/inscripciones/3/ficha').flush({
      inscripcionId: 3,
      nombre: 'Ana',
      apellido: 'Pérez',
      email: 'ana@x.com',
      fechaNacimiento: '1990-05-10',
      esMenor: false,
      estado: 'EN_REVISION',
      datos: { dni: '30123456', direccion: 'Calle 1', objetivo: 'FUERZA' },
      documentos: [],
    });
    await refrescar();
  }

  it('sin fichas para revisar no muestra nada', async () => {
    responderLista([]);
    await refrescar();
    expect(raiz().textContent?.trim()).toBe('');
  });

  it('abre la ficha y la aprueba', async () => {
    await abrirFicha();
    expect(raiz().textContent).toContain('30123456');
    expect(raiz().textContent).toContain('Ganar fuerza');
    let resuelta = false;
    fixture.componentInstance.resuelta.subscribe(() => (resuelta = true));
    boton('Aprobar').click();
    await esperar();
    http.expectOne({ method: 'POST', url: '/api/inscripciones/3/revision/aprobar' }).flush(null, {
      status: 204,
      statusText: 'No Content',
    });
    await esperar();
    responderLista([]);
    await refrescar();
    expect(resuelta).toBe(true);
  });

  it('pedir una corrección exige el motivo y lo manda', async () => {
    await abrirFicha();
    expect(boton('Pedir corrección').disabled).toBe(true);
    const motivo = raiz().querySelector<HTMLInputElement>('input[name=motivo3]')!;
    motivo.value = 'Falta el DNI del responsable';
    motivo.dispatchEvent(new Event('input'));
    await refrescar();
    boton('Pedir corrección').click();
    await esperar();
    const pedido = http.expectOne({
      method: 'POST',
      url: '/api/inscripciones/3/revision/corregir',
    });
    expect(pedido.request.body).toEqual({ motivo: 'Falta el DNI del responsable' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    responderLista([]);
    await refrescar();
    expect(raiz().textContent).toContain('Le mandamos a ana@x.com qué corregir');
  });
});
