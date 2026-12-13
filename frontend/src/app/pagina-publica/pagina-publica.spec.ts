import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { PLATFORM_ID, REQUEST_CONTEXT, TransferState } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Meta, Title } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { PaginaPublica } from './pagina-publica';
import { PaginaPublica as Pagina, srcsetFoto, textoSobre } from './pagina.modelos';
import { etiquetasDe } from './etiquetas-compartir';
import { PAGINA_INICIAL } from '../ssr/precarga';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));
const FOTO = '0b6f2c1e-8d3a-4c4e-9f1a-2b3c4d5e6f70';

function pagina(cambios: Partial<Pagina> = {}): Pagina {
  return {
    gimnasio: 'Gym Norte',
    tema: { logo: FOTO, colorPrincipal: '#1D4ED8', colorSecundario: '#FDE047' },
    publicada: true,
    bloques: [
      {
        tipo: 'PORTADA',
        visible: true,
        titulo: 'Entrená en Gym Norte',
        frase: 'Abierto todos los días',
        textoBoton: 'Inscribite',
        fotos: [FOTO],
      },
      { tipo: 'QUIENES_SOMOS', visible: true, texto: 'Somos un gimnasio\nde barrio.' },
      {
        tipo: 'ACTIVIDADES',
        visible: true,
        items: [{ nombre: 'Funcional', descripcion: 'En grupo' }],
      },
      {
        tipo: 'HORARIOS',
        visible: true,
        filas: [{ dias: 'Lunes a viernes', horario: '7 a 23 h' }],
      },
      { tipo: 'PLANES', visible: true, items: [{ nombre: 'Libre', precio: '$25.000 por mes' }] },
      { tipo: 'PROFESORES', visible: true, items: [{ nombre: 'Ana', especialidad: 'Crossfit' }] },
      { tipo: 'GALERIA', visible: true, fotos: [FOTO] },
      {
        tipo: 'CONTACTO',
        visible: true,
        direccion: 'Av. Siempreviva 742',
        whatsapp: '+5491155551234',
        instagram: 'gymnorte',
        horarioAtencion: 'De 8 a 20',
      },
    ],
    ...cambios,
  };
}

describe('PaginaPublica (/)', () => {
  let fixture: ComponentFixture<PaginaPublica>;
  let http: HttpTestingController;

  async function abrirCon(respuesta: Pagina | 'error'): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaPublica],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaPublica);
    fixture.detectChanges();
    await esperar();
    const pedido = http.expectOne('/api/pagina');
    if (respuesta === 'error') {
      pedido.flush(null, { status: 500, statusText: 'Error' });
    } else {
      pedido.flush(respuesta);
    }
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const uno = <T extends Element>(s: string) => raiz().querySelector(s) as T;

  it('muestra los ocho bloques en orden', async () => {
    await abrirCon(pagina());

    const etiquetas = Array.from(raiz().querySelectorAll('app-vista-pagina > *')).map((e) =>
      e.tagName.toLowerCase(),
    );
    expect(etiquetas).toEqual([
      'app-barra-publica',
      'app-bloque-portada',
      'app-bloque-quienes-somos',
      'app-bloque-actividades',
      'app-bloque-horarios',
      'app-bloque-planes',
      'app-bloque-profesores',
      'app-bloque-galeria',
      'app-bloque-contacto',
      'app-pie-publico',
    ]);
    expect(texto()).toContain('Entrená en Gym Norte');
    expect(texto()).toContain('$25.000 por mes');
  });

  it('aplica los colores del tema como variables CSS y elige un texto que se lea', async () => {
    await abrirCon(pagina());

    const vista = uno<HTMLElement>('app-vista-pagina');
    expect(vista.style.getPropertyValue('--color-principal')).toBe('#1D4ED8');
    expect(vista.style.getPropertyValue('--texto-sobre-principal')).toBe('#FFFFFF'); // azul oscuro → texto blanco
    expect(vista.style.getPropertyValue('--texto-sobre-secundario')).toBe('#111111'); // amarillo claro → texto oscuro
  });

  it('las fotos usan la versión adecuada a cada pantalla y las de abajo se cargan después', async () => {
    await abrirCon(pagina());

    const portada = uno<HTMLImageElement>('app-bloque-portada img');
    expect(portada.getAttribute('srcset')).toBe(srcsetFoto(FOTO));
    expect(portada.getAttribute('loading')).toBe('eager');
    expect(uno<HTMLImageElement>('app-bloque-galeria img').getAttribute('loading')).toBe('lazy');
    expect(uno<HTMLImageElement>('.logo').getAttribute('src')).toBe(`/api/media/${FOTO}/320`);
  });

  it('sin fotos en la portada, la de "Quiénes somos" se carga primero y con su lugar reservado (BUG-013)', async () => {
    const base = pagina();
    await abrirCon(
      pagina({
        bloques: base.bloques.map((b) =>
          b.tipo === 'PORTADA' ? { ...b, fotos: [] } : b.tipo === 'QUIENES_SOMOS' ? { ...b, foto: FOTO } : b,
        ),
      }),
    );

    const foto = uno<HTMLImageElement>('app-bloque-quienes-somos img');
    expect(foto.getAttribute('loading')).toBe('eager');
    expect(foto.getAttribute('fetchpriority')).toBe('high');
    expect(foto.getAttribute('width')).toBe('800');
    expect(foto.getAttribute('height')).toBe('600');
    expect(uno<HTMLImageElement>('app-bloque-galeria img').getAttribute('loading')).toBe('lazy');
  });

  it('si la portada tiene fotos, la de "Quiénes somos" espera su turno', async () => {
    const base = pagina();
    await abrirCon(
      pagina({ bloques: base.bloques.map((b) => (b.tipo === 'QUIENES_SOMOS' ? { ...b, foto: FOTO } : b)) }),
    );

    const foto = uno<HTMLImageElement>('app-bloque-quienes-somos img');
    expect(foto.getAttribute('loading')).toBe('lazy');
    expect(foto.hasAttribute('fetchpriority')).toBe(false);
    expect(foto.getAttribute('width')).toBe('800'); // el lugar se reserva igual
  });

  it('el contacto arma los enlaces con el número y el usuario, y abre afuera sin pasar datos', async () => {
    await abrirCon(pagina());

    const enlaces = Array.from(raiz().querySelectorAll<HTMLAnchorElement>('#contacto a')).map(
      (a) => ({
        href: a.getAttribute('href'),
        rel: a.getAttribute('rel'),
      }),
    );
    expect(enlaces).toEqual([
      {
        href: 'https://www.google.com/maps/search/?api=1&query=Av.%20Siempreviva%20742',
        rel: 'noopener noreferrer',
      },
      { href: 'https://wa.me/5491155551234', rel: 'noopener noreferrer' },
      { href: 'https://instagram.com/gymnorte', rel: 'noopener noreferrer' },
    ]);
  });

  it('el botón de la portada lleva al formulario de inscripción', async () => {
    await abrirCon(pagina());
    expect(uno<HTMLAnchorElement>('app-bloque-portada .boton-principal').getAttribute('href')).toBe(
      '/inscripcion',
    );
  });

  it('un texto con etiquetas se muestra como texto, nunca como HTML', async () => {
    await abrirCon(
      pagina({
        bloques: [
          { tipo: 'PORTADA', visible: true, titulo: '<img src=x onerror=alert(1)>', fotos: [] },
        ],
      }),
    );
    expect(uno('app-bloque-portada h1').textContent).toBe('<img src=x onerror=alert(1)>');
    expect(raiz().querySelector('app-bloque-portada h1 img')).toBeNull();
  });

  it('si el gimnasio no publicó nada, muestra una portada mínima con el nombre y "Ingresar"', async () => {
    await abrirCon(pagina({ publicada: false, bloques: [] }));

    expect(uno('app-bloque-portada h1').textContent).toBe('Gym Norte');
    expect(uno<HTMLAnchorElement>('app-bloque-portada .boton-principal').getAttribute('href')).toBe(
      '/ingresar',
    );
  });

  it('el encabezado lleva a /ingresar', async () => {
    await abrirCon(pagina());
    const boton = uno<HTMLAnchorElement>('.boton-ingresar');
    expect(boton.textContent?.trim()).toBe('Ingresar');
    expect(boton.getAttribute('href')).toBe('/ingresar');
  });

  it('si no se puede cargar, ofrece ir a ingresar', async () => {
    await abrirCon('error');
    expect(texto()).toContain('No se pudo cargar la página');
  });
});

describe('PaginaPublica con SSR (paso 5D-2)', () => {
  let http: HttpTestingController;
  const meta = (selector: string) => TestBed.inject(Meta).getTag(selector)?.content;

  afterEach(() => {
    http.verify();
    TestBed.inject(Meta).removeTag("property='og:image'");
  });

  it('en el navegador, si la página vino del servidor la muestra al instante y no la vuelve a pedir', async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaPublica],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TransferState).set(PAGINA_INICIAL, pagina());

    const fixture = TestBed.createComponent(PaginaPublica);
    fixture.detectChanges(); // un solo dibujo, sin esperar a nadie: igual al del servidor (hidratación)
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Entrená en Gym Norte');
    await esperar();
    http.expectNone('/api/pagina');
    // Se usa una sola vez: si se vuelve a "/" sin recargar, se pide de nuevo.
    expect(TestBed.inject(TransferState).hasKey(PAGINA_INICIAL)).toBe(false);
    expect(TestBed.inject(Title).getTitle()).toBe('Gym Norte · Entrená en Gym Norte');
  });

  it('en el servidor arma la página con lo que trajo server.ts, sin pedidos HTTP, y la deja para el navegador', async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaPublica],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: PLATFORM_ID, useValue: 'server' },
        {
          provide: REQUEST_CONTEXT,
          useValue: {
            origen: 'https://gym-norte.com',
            gimnasio: {
              slug: 'gym-norte',
              nombre: 'Gym Norte',
              zonaHoraria: 'America/Buenos_Aires',
            },
            bienvenida: 'Hola',
            pagina: pagina(),
          },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);

    const fixture = TestBed.createComponent(PaginaPublica);
    fixture.detectChanges();
    await esperar();

    http.expectNone('/api/pagina');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Entrená en Gym Norte');
    expect(TestBed.inject(TransferState).get(PAGINA_INICIAL, null)?.gimnasio).toBe('Gym Norte');
    expect(meta("property='og:image'")).toBe(`https://gym-norte.com/api/media/${FOTO}/1600`);
    expect(meta("property='og:url'")).toBe('https://gym-norte.com/');
    expect(meta("property='og:description'")).toBe('Abierto todos los días');
  });

  it('en el servidor, sin datos de server.ts (backend caído), no pide nada y deja la página vacía', async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaPublica],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: PLATFORM_ID, useValue: 'server' },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);

    const fixture = TestBed.createComponent(PaginaPublica);
    fixture.detectChanges();
    await esperar();

    http.expectNone('/api/pagina');
    expect((fixture.nativeElement as HTMLElement).querySelector('app-vista-pagina')).toBeNull();
  });
});

describe('etiquetasDe (Open Graph)', () => {
  const ORIGEN = 'https://gym-norte.com';

  it('usa la primera foto de la portada en 1600 px, con dirección absoluta', () => {
    const e = etiquetasDe(pagina(), 'Hola', ORIGEN);
    expect(e.imagen).toBe(`${ORIGEN}/api/media/${FOTO}/1600`);
    expect(e.url).toBe(`${ORIGEN}/`);
    expect(e.titulo).toBe('Gym Norte · Entrená en Gym Norte');
  });

  it('sin portada visible usa el logo, y si tampoco hay logo, ninguna foto', () => {
    const sinPortada = pagina();
    sinPortada.bloques[0].visible = false;
    expect(etiquetasDe(sinPortada, '', ORIGEN).imagen).toBe(`${ORIGEN}/api/media/${FOTO}/800`);
    expect(
      etiquetasDe({ ...sinPortada, tema: { ...sinPortada.tema, logo: null } }, '', ORIGEN).imagen,
    ).toBeNull();
  });

  it('la descripción sale de la frase, si no de "quiénes somos", si no de la bienvenida; y se recorta', () => {
    const p = pagina();
    expect(etiquetasDe(p, 'Hola', ORIGEN).descripcion).toBe('Abierto todos los días');
    (p.bloques[0] as { frase: string | null }).frase = null;
    expect(etiquetasDe(p, 'Hola', ORIGEN).descripcion).toBe('Somos un gimnasio de barrio.');
    const sinPublicar = pagina({ publicada: false });
    expect(etiquetasDe(sinPublicar, 'Hola', ORIGEN).descripcion).toBe('Hola');
    expect(etiquetasDe(sinPublicar, '', ORIGEN).titulo).toBe('Gym Norte');
    const larga = pagina({ publicada: false });
    const d = etiquetasDe(larga, 'x'.repeat(300), ORIGEN).descripcion;
    expect(d.length).toBe(160);
    expect(d.endsWith('…')).toBe(true);
  });
});

describe('textoSobre', () => {
  it('elige blanco sobre colores oscuros y oscuro sobre colores claros', () => {
    expect(textoSobre('#000000')).toBe('#ffffff');
    expect(textoSobre('#1D4ED8')).toBe('#ffffff');
    expect(textoSobre('#FFFFFF')).toBe('#111827');
    expect(textoSobre('#FDE047')).toBe('#111827');
    expect(textoSobre('no-es-color')).toBe('#ffffff');
  });
});
