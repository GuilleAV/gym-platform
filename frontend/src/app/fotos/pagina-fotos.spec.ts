import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Foto } from './fotos.service';
import { ESPERA_ENTRE_REVISIONES_MS, PaginaFotos } from './pagina-fotos';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

function foto(id: string, cambios: Partial<Foto> = {}): Foto {
  return {
    id,
    estado: 'LISTO',
    visibilidad: 'PUBLICA',
    ancho: 3000,
    alto: 2000,
    bytesTotales: 900_000,
    error: null,
    creadoEn: '2026-12-05T10:00:00Z',
    ...cambios,
  };
}

describe('PaginaFotos (/fotos)', () => {
  let fixture: ComponentFixture<PaginaFotos>;
  let http: HttpTestingController;

  async function abrirCon(fotos: Foto[]): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaFotos],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ESPERA_ENTRE_REVISIONES_MS, useValue: 5 },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaFotos);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/media').flush(fotos);
    await refrescar();
  }

  afterEach(() => {
    fixture.destroy(); // cancela cualquier revisión pendiente
    http.verify();
  });

  const texto = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const todos = <T extends Element>(s: string) =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll(s)) as T[];
  const boton = (t: string) =>
    todos<HTMLButtonElement>('button').find((b) => (b.textContent ?? '').includes(t))!;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  async function elegir(...archivos: File[]): Promise<void> {
    const input = todos<HTMLInputElement>('input[type=file]')[0];
    Object.defineProperty(input, 'files', { value: archivos, configurable: true });
    input.dispatchEvent(new Event('change'));
    await esperar();
  }

  const archivo = (nombre: string, bytes = 1000) =>
    new File([new Uint8Array(bytes)], nombre, { type: 'image/jpeg' });

  it('muestra las miniaturas de 320 px de las fotos listas', async () => {
    await abrirCon([foto('a'), foto('b', { visibilidad: 'PRIVADA' })]);

    const imagenes = todos<HTMLImageElement>('img');
    expect(imagenes.map((i) => i.getAttribute('src'))).toEqual([
      '/api/media/a/320',
      '/api/media/b/320',
    ]);
    expect(imagenes[0].getAttribute('loading')).toBe('lazy');
    expect(texto()).toContain('Fotos (2)');
    expect(texto()).toContain('Privada');
  });

  it('sube cada archivo elegido, de a uno, con su visibilidad, y refresca la lista', async () => {
    await abrirCon([]);
    await elegir(archivo('uno.jpg'), archivo('dos.jpg'));

    const primera = http.expectOne('/api/media');
    expect(primera.request.method).toBe('POST');
    const datos = primera.request.body as FormData;
    expect((datos.get('archivo') as File).name).toBe('uno.jpg');
    expect(datos.get('visibilidad')).toBe('PUBLICA');
    primera.flush({ id: 'n1', estado: 'PROCESANDO' }, { status: 202, statusText: 'Accepted' });
    await esperar();

    const segunda = http.expectOne((r) => r.method === 'POST' && r.url === '/api/media');
    expect(((segunda.request.body as FormData).get('archivo') as File).name).toBe('dos.jpg');
    segunda.flush({ id: 'n2', estado: 'PROCESANDO' }, { status: 202, statusText: 'Accepted' });
    await esperar();

    http.expectOne((r) => r.method === 'GET').flush([foto('n1'), foto('n2')]);
    await refrescar();
    expect(texto()).toContain('uno.jpg: subida, procesando');
    expect(texto()).toContain('Fotos (2)');
  });

  it('con "Privada" marcada, la sube como privada', async () => {
    await abrirCon([]);
    todos<HTMLInputElement>('input[type=checkbox]')[0].click();
    await refrescar();
    await elegir(archivo('secreta.jpg'));

    const pedido = http.expectOne((r) => r.method === 'POST');
    expect((pedido.request.body as FormData).get('visibilidad')).toBe('PRIVADA');
    pedido.flush({ id: 'p', estado: 'PROCESANDO' }, { status: 202, statusText: 'Accepted' });
    await esperar();
    http.expectOne((r) => r.method === 'GET').flush([foto('p', { visibilidad: 'PRIVADA' })]);
    await refrescar();
  });

  it('un archivo de más de 20 MB no se sube y lo dice', async () => {
    await abrirCon([]);
    await elegir(archivo('enorme.jpg', 21 * 1024 * 1024));
    await esperar();
    http.expectOne((r) => r.method === 'GET').flush([]);
    await refrescar();

    expect(texto()).toContain('enorme.jpg: no se pudo subir — Pesa más de 20 MB');
  });

  it('si el backend rechaza el archivo, muestra el motivo', async () => {
    await abrirCon([]);
    await elegir(archivo('falsa.jpg'));
    http
      .expectOne((r) => r.method === 'POST')
      .flush(
        { errores: ['archivo: Formato no soportado: subí una foto JPG, PNG o WebP'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await esperar();
    http.expectOne((r) => r.method === 'GET').flush([]);
    await refrescar();

    expect(texto()).toContain('Formato no soportado: subí una foto JPG, PNG o WebP');
  });

  it('mientras alguna se procesa, se refresca sola y deja de preguntar al terminar', async () => {
    await abrirCon([foto('x', { estado: 'PROCESANDO', ancho: null, alto: null })]);
    expect(texto()).toContain('Procesando…');

    await esperar(20);
    http.expectOne('/api/media').flush([foto('x')]);
    await refrescar();
    expect(todos('img').length).toBe(1);

    await esperar(20);
    http.expectNone('/api/media'); // ya no hay nada procesándose: no vuelve a preguntar
  });

  it('una foto que no se pudo procesar muestra el motivo', async () => {
    await abrirCon([
      foto('e', { estado: 'ERROR', error: 'No se pudo leer la imagen: puede estar dañada' }),
    ]);
    expect(texto()).toContain('puede estar dañada');
  });

  it('borrar pide confirmar con un segundo clic y saca la foto', async () => {
    await abrirCon([foto('a'), foto('b')]);
    boton('Borrar').click();
    await refrescar();
    expect(texto()).toContain('Sí, borrar');

    boton('Sí, borrar').click();
    await esperar();
    const pedido = http.expectOne('/api/media/a');
    expect(pedido.request.method).toBe('DELETE');
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();

    expect(texto()).toContain('Fotos (1)');
  });

  it('"No" cancela el borrado sin llamar al backend', async () => {
    await abrirCon([foto('a')]);
    boton('Borrar').click();
    await refrescar();
    boton('No').click();
    await refrescar();

    expect(texto()).not.toContain('Sí, borrar');
  });
});
