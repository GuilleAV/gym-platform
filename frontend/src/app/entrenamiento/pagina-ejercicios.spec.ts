import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Ejercicio, Musculo } from './ejercicios.service';
import { PaginaEjercicios } from './pagina-ejercicios';

const esperar = (ms = 0) => new Promise((resolver) => setTimeout(resolver, ms));

const MUSCULOS: Musculo[] = [
  { codigo: 'CUADRICEPS', nombre: 'Cuádriceps', grupo: 'PIERNAS' },
  { codigo: 'GLUTEOS', nombre: 'Glúteos', grupo: 'PIERNAS' },
  { codigo: 'DORSAL', nombre: 'Dorsal ancho', grupo: 'ESPALDA' },
];
const SENTADILLA: Ejercicio = {
  id: 1,
  nombre: 'Sentadilla con barra',
  descripcion: 'Bajar y subir',
  equipo: 'BARRA',
  medida: 'REPETICIONES',
  origen: 'FABRICA',
  videoUrl: null,
  activo: true,
  principales: ['CUADRICEPS'],
  secundarios: ['GLUTEOS'],
};
const PROPIO: Ejercicio = {
  ...SENTADILLA,
  id: 2,
  nombre: 'Remo con banda',
  equipo: 'BANDA',
  origen: 'GIMNASIO',
  principales: ['DORSAL'],
  secundarios: [],
};

describe('PaginaEjercicios (/ejercicios)', () => {
  let fixture: ComponentFixture<PaginaEjercicios>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaEjercicios],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaEjercicios);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/ejercicios/musculos').flush(MUSCULOS);
    await esperar();
    http.expectOne((r) => r.url === '/api/ejercicios').flush([SENTADILLA, PROPIO]);
    await refrescar();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const botones = (t: string) =>
    Array.from(raiz().querySelectorAll('button')).filter((b) =>
      (b.textContent ?? '').includes(t),
    ) as HTMLButtonElement[];

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function escribir(selector: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement>(selector)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  }

  it('cada ejercicio muestra su mapa muscular, con los principales en el color del gimnasio', () => {
    const filas = raiz().querySelectorAll('.fila');
    const mapa = filas[0].querySelector('app-mapa-muscular')!;
    expect(mapa.querySelector('[data-musculo="CUADRICEPS"]')!.classList).toContain('principal');
    expect(mapa.querySelector('[data-musculo="GLUTEOS"]')!.classList).toContain('secundario');
  });

  it('tocar un músculo en el mapa filtra por su grupo, y tocarlo otra vez quita el filtro', async () => {
    const mapa = raiz().querySelector('.mapa-filtro app-mapa-muscular')!;
    mapa.querySelector('[data-musculo="DORSAL"]')!.dispatchEvent(new Event('click'));
    await esperar();
    const pedido = http.expectOne((r) => r.url === '/api/ejercicios');
    expect(pedido.request.params.get('grupo')).toBe('ESPALDA');
    pedido.flush([PROPIO]);
    await refrescar();
    expect(raiz().querySelector<HTMLSelectElement>('select[name=grupo]')!.value).toBe('ESPALDA');

    mapa.querySelector('[data-musculo="DORSAL"]')!.dispatchEvent(new Event('click'));
    await esperar();
    const otra = http.expectOne((r) => r.url === '/api/ejercicios');
    expect(otra.request.params.has('grupo')).toBe(false);
    otra.flush([SENTADILLA, PROPIO]);
    await refrescar();
  });

  it('lista los ejercicios con sus músculos y solo deja editar los propios', () => {
    expect(texto()).toContain('Sentadilla con barra');
    expect(texto()).toContain('De fábrica · Barra');
    expect(texto()).toContain('Cuádriceps');
    expect(texto()).toContain('Propio · Banda elástica');
    expect(botones('Editar')).toHaveLength(1); // solo el propio
  });

  it('busca cuando se deja de escribir, no con cada tecla', async () => {
    escribir('input[name=buscar]', 's');
    escribir('input[name=buscar]', 'sen');
    await esperar(300);
    const pedido = http.expectOne((r) => r.url === '/api/ejercicios');
    expect(pedido.request.params.get('q')).toBe('sen');
    pedido.flush([SENTADILLA]);
    await refrescar();
    expect(texto()).not.toContain('Remo con banda');
  });

  it('crea un ejercicio propio con sus músculos (marcar uno como principal lo saca de secundarios)', async () => {
    botones('Nuevo ejercicio')[0].click();
    await refrescar();
    escribir('input[name=nombre]', 'Sentadilla sumo');
    raiz().querySelector<HTMLInputElement>('input[name="secundarios-GLUTEOS"]')!.click();
    raiz().querySelector<HTMLInputElement>('input[name="principales-GLUTEOS"]')!.click();
    raiz().querySelector<HTMLInputElement>('input[name="principales-CUADRICEPS"]')!.click();
    await refrescar();
    botones('Guardar')[0].click();
    await refrescar();

    const pedido = http.expectOne((r) => r.url === '/api/ejercicios' && r.method === 'POST');
    expect(pedido.request.body).toEqual({
      nombre: 'Sentadilla sumo',
      descripcion: null,
      equipo: 'MANCUERNAS',
      medida: 'REPETICIONES',
      principales: ['GLUTEOS', 'CUADRICEPS'],
      secundarios: [],
      videoUrl: null,
    });
    pedido.flush({ id: 3 }, { status: 201, statusText: 'Created' });
    await refrescar();
    http
      .expectOne((r) => r.url === '/api/ejercicios' && r.method === 'GET')
      .flush([SENTADILLA, PROPIO]);
    await refrescar();
    expect(texto()).toContain('"Sentadilla sumo" guardado.');
  });

  it('muestra los errores del servidor con el nombre del campo', async () => {
    botones('Nuevo ejercicio')[0].click();
    await refrescar();
    botones('Guardar')[0].click();
    await refrescar();
    http
      .expectOne((r) => r.method === 'POST')
      .flush(
        { errores: ['nombre: obligatorio', 'principales: elegí al menos un músculo principal'] },
        { status: 400, statusText: 'Bad' },
      );
    await refrescar();
    expect(texto()).toContain('Nombre: obligatorio');
    expect(texto()).toContain('Músculos principales: elegí al menos un músculo principal');
  });

  it('edita un propio con PUT y oculta uno de fábrica', async () => {
    botones('Editar')[0].click();
    await refrescar();
    expect(raiz().querySelector<HTMLInputElement>('input[name=nombre]')!.value).toBe(
      'Remo con banda',
    );
    botones('Guardar')[0].click();
    await refrescar();
    http
      .expectOne((r) => r.url === '/api/ejercicios/2' && r.method === 'PUT')
      .flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    http.expectOne((r) => r.method === 'GET').flush([SENTADILLA, PROPIO]);
    await refrescar();

    botones('Ocultar')[0].click();
    await refrescar();
    const ocultar = http.expectOne('/api/ejercicios/1/visible');
    expect(ocultar.request.body).toEqual({ visible: false });
    ocultar.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    http.expectOne((r) => r.method === 'GET').flush([{ ...SENTADILLA, activo: false }, PROPIO]);
    await refrescar();
    expect(texto()).toContain('no aparece al armar rutinas');
  });
});
