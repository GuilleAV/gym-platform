import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PaginaPanel } from './pagina-panel';
import { NAVEGAR_A_OTRO_DOMINIO, sugerirSlug } from './panel.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const GIMNASIOS = [
  {
    id: 1,
    slug: 'gym-norte',
    nombre: 'Gym Norte',
    estado: 'ACTIVO',
    dominios: ['gym-norte.localhost'],
  },
];

describe('PaginaPanel (panel de la plataforma)', () => {
  let fixture: ComponentFixture<PaginaPanel>;
  let http: HttpTestingController;
  let navegar: ReturnType<typeof vi.fn>;

  beforeEach(async () => {
    navegar = vi.fn();
    await TestBed.configureTestingModule({
      imports: [PaginaPanel],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: NAVEGAR_A_OTRO_DOMINIO, useValue: navegar },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaPanel);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const texto = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const elemento = <T extends Element>(s: string) =>
    (fixture.nativeElement as HTMLElement).querySelector(s) as T;
  const boton = (t: string) =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find((b) =>
      (b.textContent ?? '').includes(t),
    ) as HTMLButtonElement;

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function escribir(selector: string, valor: string): void {
    const input = elemento<HTMLInputElement>(selector);
    input.value = valor;
    input.dispatchEvent(new Event('input'));
  }

  /** Abre el panel con sesión iniciada y la lista de gimnasios (el superadmin ve también los diseñadores). */
  async function abrirConSesion(roles: string[] = ['SUPERADMIN']): Promise<void> {
    http
      .expectOne('/api/panel/sesion/yo')
      .flush({ email: 'yo@plataforma.com', nombre: 'Guille', roles });
    await esperar();
    http.expectOne('/api/panel/gimnasios').flush(GIMNASIOS);
    await refrescar();
    if (roles.includes('SUPERADMIN')) {
      http.expectOne('/api/panel/disenadores').flush([]);
      await refrescar();
    }
  }

  function completarNuevo(): void {
    escribir('input[name=nombre]', 'Gym Sur Córdoba');
    escribir('input[name=dominio]', 'gym-sur.localhost');
    escribir('input[name=emailAdministrador]', 'ana@gym-sur.com');
    escribir('input[name=nombreAdministrador]', 'Ana');
  }

  it('sin sesión muestra el ingreso del superadmin, con autocomplete para guardar la contraseña', async () => {
    http.expectOne('/api/panel/sesion/yo').flush(null, { status: 401, statusText: 'Unauthorized' });
    await refrescar();

    expect(texto()).toContain('Panel de la plataforma');
    expect(elemento('input[type=email]').getAttribute('autocomplete')).toBe('username');
    expect(elemento('input[type=password]').getAttribute('autocomplete')).toBe('current-password');
  });

  it('al ingresar bien renueva el CSRF y muestra los gimnasios', async () => {
    http.expectOne('/api/panel/sesion/yo').flush(null, { status: 401, statusText: 'Unauthorized' });
    await refrescar();
    escribir('input[type=email]', 'yo@plataforma.com');
    escribir('input[type=password]', 'mi-clave');
    elemento<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    await esperar();

    const pedido = http.expectOne('/api/panel/sesion/ingresar');
    expect(pedido.request.body).toEqual({ email: 'yo@plataforma.com', clave: 'mi-clave' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/panel/sesion/csrf').flush(null);
    await esperar();
    await abrirConSesion();

    expect(texto()).toContain('Hola, Guille');
    expect(texto()).toContain('Gym Norte');
    expect(texto()).toContain('gym-norte.localhost');
  });

  it('con credenciales inválidas muestra un mensaje genérico', async () => {
    http.expectOne('/api/panel/sesion/yo').flush(null, { status: 401, statusText: 'Unauthorized' });
    await refrescar();
    escribir('input[type=email]', 'yo@plataforma.com');
    escribir('input[type=password]', 'mala');
    elemento<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne('/api/panel/sesion/ingresar')
      .flush(null, { status: 401, statusText: 'Unauthorized' });
    await refrescar();

    expect(texto()).toContain('Correo o contraseña incorrectos');
  });

  it('el identificador se sugiere a partir del nombre, sin acentos ni espacios', async () => {
    await abrirConSesion();
    escribir('input[name=nombre]', 'Gym Sur Córdoba');
    await refrescar();

    expect(elemento<HTMLInputElement>('input[name=slug]').value).toBe('gym-sur-cordoba');
  });

  it('si el identificador se escribió a mano, cambiar el nombre no lo pisa', async () => {
    await abrirConSesion();
    escribir('input[name=slug]', 'mi-slug');
    escribir('input[name=nombre]', 'Otro Nombre');
    await refrescar();

    expect(elemento<HTMLInputElement>('input[name=slug]').value).toBe('mi-slug');
  });

  it('crear un gimnasio manda el pedido, avisa que salió la invitación y refresca la lista', async () => {
    await abrirConSesion();
    completarNuevo();
    await refrescar();
    expect(boton('Crear gimnasio').disabled).toBe(false);
    elemento<HTMLFormElement>('form:last-of-type').dispatchEvent(new Event('submit'));
    await esperar();

    const pedido = http.expectOne('/api/panel/gimnasios');
    expect(pedido.request.method).toBe('POST');
    expect(pedido.request.body).toEqual({
      nombre: 'Gym Sur Córdoba',
      slug: 'gym-sur-cordoba',
      dominio: 'gym-sur.localhost',
      emailAdministrador: 'ana@gym-sur.com',
      nombreAdministrador: 'Ana',
    });
    pedido.flush(
      {
        id: 2,
        slug: 'gym-sur-cordoba',
        url: 'http://gym-sur.localhost:4200',
        invitacionEnviada: true,
      },
      {
        status: 201,
        statusText: 'Created',
      },
    );
    await esperar();
    http.expectOne('/api/panel/gimnasios').flush([
      ...GIMNASIOS,
      {
        id: 2,
        slug: 'gym-sur-cordoba',
        nombre: 'Gym Sur Córdoba',
        estado: 'ACTIVO',
        dominios: ['gym-sur.localhost'],
      },
    ]);
    await refrescar();

    expect(texto()).toContain('Listo: creamos Gym Sur Córdoba');
    expect(texto()).toContain('le mandamos la invitación a ana@gym-sur.com');
    expect(elemento('table').textContent).toContain('gym-sur-cordoba');
  });

  it('si el backend rechaza el pedido, muestra cada error', async () => {
    await abrirConSesion();
    completarNuevo();
    await refrescar();
    elemento<HTMLFormElement>('form:last-of-type').dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne('/api/panel/gimnasios')
      .flush(
        { errores: ['slug: Ya existe un gimnasio con ese identificador'] },
        { status: 409, statusText: 'Conflict' },
      );
    await refrescar();

    expect(texto()).toContain('Ya existe un gimnasio con ese identificador');
  });

  it('"Entrar" pide el pase y lleva al navegador al dominio del gimnasio', async () => {
    await abrirConSesion();
    boton('Entrar').click();
    await esperar();

    const pedido = http.expectOne('/api/panel/gimnasios/1/entrar');
    expect(pedido.request.method).toBe('POST');
    pedido.flush({ url: 'http://gym-norte.localhost:4200/soporte#t=PASE' });
    await refrescar();

    expect(navegar).toHaveBeenCalledWith('http://gym-norte.localhost:4200/soporte#t=PASE');
  });

  it('si el gimnasio ya no está activo, lo dice y no se va del panel', async () => {
    await abrirConSesion();
    boton('Entrar').click();
    await esperar();
    http
      .expectOne('/api/panel/gimnasios/1/entrar')
      .flush(
        { errores: ['gimnasio: no existe o no está activo'] },
        { status: 404, statusText: 'Not Found' },
      );
    await refrescar();

    expect(texto()).toContain('Ese gimnasio no existe o no está activo');
    expect(navegar).not.toHaveBeenCalled();
  });

  it('un diseñador de la plataforma solo ve sus gimnasios y "Entrar": ni el alta ni los diseñadores', async () => {
    await abrirConSesion(['DISENADOR']);

    expect(texto()).toContain('Tus gimnasios');
    expect(boton('Entrar')).toBeTruthy();
    expect(texto()).not.toContain('Nuevo gimnasio');
    expect(texto()).not.toContain('Diseñadores de la plataforma');
  });

  it('el superadmin invita diseñadores y les marca gimnasios', async () => {
    http
      .expectOne('/api/panel/sesion/yo')
      .flush({ email: 'yo@plataforma.com', nombre: 'Guille', roles: ['SUPERADMIN'] });
    await esperar();
    http.expectOne('/api/panel/gimnasios').flush(GIMNASIOS);
    await refrescar();
    http
      .expectOne('/api/panel/disenadores')
      .flush([{ id: 7, email: 'dani@x.com', nombre: 'Dani', estado: 'ACTIVO', gimnasios: [] }]);
    await refrescar();

    const casilla = elemento<HTMLInputElement>('app-seccion-disenadores input[type=checkbox]');
    casilla.click();
    await esperar();
    const asignacion = http.expectOne('/api/panel/disenadores/7/gimnasios');
    expect(asignacion.request.method).toBe('PUT');
    expect(asignacion.request.body).toEqual({ gimnasios: [1] });
    asignacion.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();

    escribir('input[name=nombreDisenador]', 'Eli');
    escribir('input[name=emailDisenador]', 'eli@x.com');
    await refrescar();
    elemento<HTMLFormElement>('app-seccion-disenadores form').dispatchEvent(new Event('submit'));
    await esperar();
    const invitacion = http.expectOne(
      (r) => r.method === 'POST' && r.url === '/api/panel/disenadores',
    );
    expect(invitacion.request.body).toEqual({ email: 'eli@x.com', nombre: 'Eli' });
    invitacion.flush({ invitacionEnviada: true }, { status: 201, statusText: 'Created' });
    await esperar();
    http.expectOne('/api/panel/disenadores').flush([]);
    await refrescar();
    expect(texto()).toContain('le mandamos la invitación a eli@x.com');
  });

  it('con el formulario incompleto no se puede crear', async () => {
    await abrirConSesion();
    escribir('input[name=nombre]', 'Solo el nombre');
    await refrescar();

    expect(boton('Crear gimnasio').disabled).toBe(true);
  });
});

describe('sugerirSlug', () => {
  it('pasa a minúsculas, saca acentos y cambia lo demás por guiones', () => {
    expect(sugerirSlug('Gym Sur Córdoba')).toBe('gym-sur-cordoba');
    expect(sugerirSlug('  Power   Fit!! ')).toBe('power-fit');
    expect(sugerirSlug('Ñandú 24hs')).toBe('nandu-24hs');
  });
});
