import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Foto } from '../fotos/fotos.service';
import { Bloque } from '../pagina-publica/pagina.modelos';
import { erroresPorBloque } from './catalogo';
import { Borrador } from './editor.service';
import { PaginaEditor } from './pagina-editor';
import { TemaService } from '../tema/tema.service';
import { SesionService } from '../sesion/sesion.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));
const F1 = '11111111-1111-4111-8111-111111111111';
const F2 = '22222222-2222-4222-8222-222222222222';

function foto(id: string, cambios: Partial<Foto> = {}): Foto {
  return {
    id,
    estado: 'LISTO',
    visibilidad: 'PUBLICA',
    ancho: 800,
    alto: 600,
    bytesTotales: 1,
    error: null,
    creadoEn: '',
    ...cambios,
  };
}

function borrador(bloques: Bloque[], cambios: Partial<Borrador> = {}): Borrador {
  return {
    contenido: { bloques },
    cambiosSinPublicar: false,
    publicadaEn: '2026-12-05T10:00:00Z',
    tema: { logo: null, colorPrincipal: '#1D4ED8', colorSecundario: '#F59E0B' },
    ...cambios,
  };
}

const PORTADA: Bloque = {
  tipo: 'PORTADA',
  visible: true,
  titulo: 'Gym Norte',
  textoBoton: 'Inscribite',
  fotos: [],
};
const GALERIA: Bloque = { tipo: 'GALERIA', visible: true, fotos: [F1] };

describe('PaginaEditor (/pagina)', () => {
  let fixture: ComponentFixture<PaginaEditor>;
  let http: HttpTestingController;

  async function abrirCon(bloques: Bloque[], fotos: Foto[] = [foto(F1), foto(F2)]): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaEditor],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaEditor);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/pagina/borrador').flush(borrador(bloques));
    http.expectOne('/api/media').flush(fotos);
    await refrescar();
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const todos = <T extends Element>(s: string) => Array.from(raiz().querySelectorAll(s)) as T[];
  const boton = (t: string) =>
    todos<HTMLButtonElement>('button').find((b) => (b.textContent ?? '').trim() === t)!;
  const titulos = () => todos('.bloque-editor h3').map((h) => h.textContent?.trim());

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function escribir(elemento: HTMLInputElement, valor: string): void {
    elemento.value = valor;
    elemento.dispatchEvent(new Event('input'));
  }

  it('muestra cada bloque del borrador con sus campos', async () => {
    await abrirCon([PORTADA, GALERIA]);

    expect(titulos()).toEqual(['Portada', 'Galería']);
    expect(todos<HTMLInputElement>('input[name=titulo]')[0].value).toBe('Gym Norte');
    expect(texto()).toContain('Publicada por última vez');
  });

  it('editar, ordenar y apagar marcan cambios sin guardar; guardar manda los bloques en ese orden', async () => {
    await abrirCon([PORTADA, GALERIA]);
    escribir(todos<HTMLInputElement>('input[name=titulo]')[0], 'Nuevo título');
    todos<HTMLButtonElement>('button[aria-label=Bajar]')[0].click();
    await refrescar();
    todos<HTMLInputElement>('.encabezado-bloque input[type=checkbox]')[0].click(); // apaga la galería (ahora primera)
    await refrescar();

    expect(titulos()).toEqual(['Galería', 'Portada']);
    expect(texto()).toContain('Hay cambios sin guardar');
    boton('Guardar borrador').click();
    await esperar();

    const pedido = http.expectOne('/api/pagina/borrador');
    expect(pedido.request.method).toBe('PUT');
    expect(pedido.request.body).toEqual({
      bloques: [
        { ...GALERIA, visible: false },
        { ...PORTADA, titulo: 'Nuevo título' },
      ],
    });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    expect(texto()).toContain('Borrador guardado');
  });

  it('agregar ofrece solo los bloques que faltan, y quitar lo saca', async () => {
    await abrirCon([PORTADA, GALERIA]);
    const opciones = Array.from(
      raiz().querySelector<HTMLSelectElement>('select[name=nuevo]')!.options,
    ).map((o) => o.value);
    expect(opciones).not.toContain('PORTADA');
    expect(opciones).toContain('CONTACTO');

    const select = raiz().querySelector<HTMLSelectElement>('select[name=nuevo]')!;
    select.value = 'CONTACTO';
    select.dispatchEvent(new Event('change'));
    await refrescar();
    expect(titulos()).toEqual(['Portada', 'Galería', 'Contacto']);

    todos<HTMLButtonElement>('.encabezado-bloque button')
      .filter((b) => b.textContent?.trim() === 'Quitar')[1]
      .click();
    await refrescar();
    expect(titulos()).toEqual(['Portada', 'Contacto']);
  });

  it('las fotos se eligen de la galería pública, en el orden de los clics', async () => {
    await abrirCon(
      [{ ...GALERIA, fotos: [] }],
      [foto(F1), foto(F2), foto('privada', { visibilidad: 'PRIVADA' })],
    );
    const miniaturas = todos<HTMLButtonElement>('.miniatura');
    expect(miniaturas.length).toBe(2); // la privada no se ofrece

    miniaturas[1].click();
    await refrescar();
    todos<HTMLButtonElement>('.miniatura')[0].click();
    await refrescar();
    boton('Guardar borrador').click();
    await esperar();

    expect(http.expectOne('/api/pagina/borrador').request.body.bloques[0].fotos).toEqual([F2, F1]);
  });

  it('en la portada se elige cómo pasan las fotos (por defecto: solas, con fundido)', async () => {
    await abrirCon([PORTADA]);
    const efecto = raiz().querySelector<HTMLSelectElement>('select[name=efecto]')!;
    expect(efecto.value).toBe('FUNDIDO');
    efecto.value = 'DESLIZAR';
    efecto.dispatchEvent(new Event('change'));
    await refrescar();
    const velocidad = raiz().querySelector<HTMLSelectElement>('select[name=velocidad]')!;
    velocidad.value = 'RAPIDA';
    velocidad.dispatchEvent(new Event('change'));
    await refrescar();
    boton('Guardar borrador').click();
    await esperar();

    const bloque = http.expectOne('/api/pagina/borrador').request.body.bloques[0];
    expect(bloque.efecto).toBe('DESLIZAR');
    expect(bloque.velocidad).toBe('RAPIDA');
  });

  it('los errores del backend aparecen debajo del bloque que corresponde', async () => {
    await abrirCon([PORTADA, GALERIA]);
    escribir(todos<HTMLInputElement>('input[name=titulo]')[0], '');
    await refrescar(); // "Guardar borrador" se habilita recién cuando hay cambios
    boton('Guardar borrador').click();
    await esperar();
    http
      .expectOne('/api/pagina/borrador')
      .flush(
        { errores: ['bloques[0].titulo: obligatorio'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await refrescar();

    const primerBloque = todos('.bloque-editor')[0];
    expect(primerBloque.textContent).toContain('titulo: obligatorio');
    expect(todos('.bloque-editor')[1].querySelector('.error')).toBeNull();
  });

  it('publicar guarda primero los cambios y después publica', async () => {
    await abrirCon([PORTADA]);
    escribir(todos<HTMLInputElement>('input[name=frase]')[0], 'Vení a entrenar');
    boton('Publicar').click();
    await esperar();

    http
      .expectOne((r) => r.method === 'PUT')
      .flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/pagina/publicar').flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http
      .expectOne('/api/pagina/borrador')
      .flush(borrador([{ ...PORTADA, frase: 'Vení a entrenar' }]));
    await refrescar();

    expect(texto()).toContain('¡Publicada!');
  });

  it('el diseñador no ve "Colores y logo"', async () => {
    await abrirCon([PORTADA]);
    expect(texto()).not.toContain('Colores y logo');
  });

  it('el superadmin cambia colores y logo, y la vista previa los usa enseguida', async () => {
    await abrirCon([PORTADA]);
    TestBed.inject(SesionService).usuario.set({
      email: 'yo@x.com',
      nombre: 'Superadmin',
      gimnasio: 'gym',
      roles: ['SUPERADMIN', 'ADMINISTRADOR'],
    });
    await refrescar();
    expect(texto()).toContain('Colores y logo');

    const color = raiz().querySelector<HTMLInputElement>('input[name=colorPrincipal]')!;
    color.value = '#112233';
    color.dispatchEvent(new Event('input'));
    // El selector del logo es el último (el primero es el de las fotos de la portada).
    todos<HTMLElement>('app-selector-fotos')
      .at(-1)!
      .querySelector<HTMLButtonElement>('.miniatura')!
      .click();
    await refrescar();
    boton('Guardar colores y logo').click();
    await esperar();

    const pedido = http.expectOne('/api/pagina/tema');
    expect(pedido.request.method).toBe('PUT');
    expect(pedido.request.body).toEqual({
      logo: F1,
      colorPrincipal: '#112233',
      colorSecundario: '#F59E0B',
    });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    expect(texto()).toContain('Colores y logo guardados');

    boton('Vista previa').click();
    await refrescar();
    expect(
      raiz()
        .querySelector<HTMLElement>('app-vista-pagina')!
        .style.getPropertyValue('--color-principal'),
    ).toBe('#112233');
  });

  it('el superadmin elige el fondo oscuro; si el color casi no se ve, se le avisa', async () => {
    await abrirCon([PORTADA]);
    TestBed.inject(SesionService).usuario.set({
      email: 'yo@x.com',
      nombre: 'Superadmin',
      gimnasio: 'gym',
      roles: ['SUPERADMIN'],
    });
    await refrescar();

    const color = raiz().querySelector<HTMLInputElement>('input[name=colorPrincipal]')!;
    color.value = '#96f500'; // el lima de DARE: sobre blanco no se ve
    color.dispatchEvent(new Event('input'));
    await refrescar();
    expect(texto()).toContain('casi no se distingue del fondo');

    raiz().querySelector<HTMLInputElement>('input[name=modo][value=OSCURO]')!.click();
    await refrescar();
    expect(texto()).not.toContain('casi no se distingue del fondo');

    boton('Guardar colores y logo').click();
    await esperar();
    const pedido = http.expectOne('/api/pagina/tema');
    expect(pedido.request.body).toEqual(
      expect.objectContaining({ colorPrincipal: '#96F500', modo: 'OSCURO' }),
    );
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    // La app entera toma el tema nuevo sin recargar.
    expect(TestBed.inject(TemaService).modo()).toBe('OSCURO');
  });

  it('la vista previa usa el mismo dibujo que la página pública y solo los bloques visibles', async () => {
    await abrirCon([PORTADA, { ...GALERIA, visible: false }]);
    boton('Vista previa').click();
    await refrescar();

    expect(raiz().querySelector('app-vista-pagina')).toBeTruthy();
    expect(raiz().querySelector('app-bloque-portada')).toBeTruthy();
    expect(raiz().querySelector('app-bloque-galeria')).toBeNull();
  });

  it('el historial permite copiar una versión anterior al borrador', async () => {
    await abrirCon([PORTADA]);
    boton('Ver versiones publicadas').click();
    await esperar();
    http.expectOne('/api/pagina/versiones').flush([
      {
        id: 9,
        estado: 'PUBLICADA',
        publicadaEn: '2026-12-05T10:00:00Z',
        publicadaPor: 'usuario:1',
      },
      {
        id: 4,
        estado: 'ARCHIVADA',
        publicadaEn: '2026-12-01T09:00:00Z',
        publicadaPor: 'usuario:1',
      },
    ]);
    await refrescar();
    boton('Restaurar').click();
    await esperar();
    http
      .expectOne('/api/pagina/versiones/4/restaurar')
      .flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http
      .expectOne('/api/pagina/borrador')
      .flush(borrador([{ ...PORTADA, titulo: 'La de antes' }], { cambiosSinPublicar: true }));
    await refrescar();

    expect(todos<HTMLInputElement>('input[name=titulo]')[0].value).toBe('La de antes');
    expect(texto()).toContain('Revisala y publicala');
  });
});

describe('erroresPorBloque', () => {
  it('reparte los errores por bloque y deja los generales aparte', () => {
    const mapa = erroresPorBloque([
      'bloques[0].titulo: obligatorio',
      'bloques[2].items[1].nombre: obligatorio',
      'fotos: x no existe',
    ]);
    expect(mapa.get(0)).toEqual(['titulo: obligatorio']);
    expect(mapa.get(2)).toEqual(['items[1].nombre: obligatorio']);
    expect(mapa.get(-1)).toEqual(['fotos: x no existe']);
  });
});
