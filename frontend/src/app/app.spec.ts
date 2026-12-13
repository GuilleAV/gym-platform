import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { routes } from './app.routes';
import { App, marcoPara, textoDeEspera } from './app';

/** Deja correr las promesas pendientes (cada `await` del servicio) antes de responder la siguiente petición. */
const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('App (pantalla del gimnasio)', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter(routes)],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(App);
    fixture.detectChanges(); // dispara ngOnInit → sesion.iniciar()
    await TestBed.inject(Router).navigateByUrl('/ingresar'); // el ingreso va en el <router-outlet>
  });

  afterEach(() => {
    responderExtras();
    http.verify(); // ninguna petición quedó sin responder ni hubo peticiones de más
  });

  /**
   * Pedidos "de adorno" que no son el foco de estos tests: el tema del gimnasio (ADR-0017) y el entrenamiento de hoy
   * del alumno en el inicio. Se responden para que http.verify() controle el resto.
   */
  function responderExtras(): void {
    for (const pedido of http.match('/api/pagina')) {
      pedido.flush({
        gimnasio: 'Gym Norte',
        tema: { logo: null, colorPrincipal: '#1D4ED8', colorSecundario: '#F59E0B', modo: 'CLARO' },
        bloques: [],
        publicada: false,
      });
    }
    for (const pedido of http.match('/api/mi-entrenamiento')) {
      pedido.flush({ rutinas: [], sesionEnCurso: null });
    }
  }

  /** Responde en orden las peticiones de arranque. */
  async function arrancar(usuario: object | null): Promise<void> {
    http
      .expectOne('/api/gimnasio')
      .flush({ slug: 'gym-norte', nombre: 'Gym Norte', zonaHoraria: 'UTC' });
    await esperar();
    http.expectOne('/api/gimnasio/bienvenida').flush({ mensaje: '¡Bienvenido a Gym Norte!' });
    await esperar();
    http.expectOne('/api/sesion/csrf').flush(null);
    await esperar();
    const yo = http.expectOne('/api/sesion/actual');
    if (usuario) {
      yo.flush(usuario);
    } else {
      yo.flush(null, { status: 204, statusText: 'No Content' }); // visitante: sin error (BUG-012)
    }
    await esperar();
    await fixture.whenStable();
    responderExtras();
    await esperar();
  }

  const texto = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const elemento = <T extends Element>(selector: string) =>
    (fixture.nativeElement as HTMLElement).querySelector(selector) as T;
  const boton = (textoBoton: string) =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find((b) =>
      (b.textContent ?? '').includes(textoBoton),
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

  /** Después de entrar: el servicio pide el nuevo CSRF y carga al usuario. */
  async function completarIngreso(nombre = 'Ana'): Promise<void> {
    await esperar();
    http.expectOne('/api/sesion/csrf').flush(null);
    await esperar();
    http
      .expectOne('/api/sesion/actual')
      .flush({ email: 'ana@correo.com', nombre, gimnasio: 'gym-norte' });
    await refrescar();
  }

  function ingresarCon(email: string, clave: string): void {
    escribir('app-paso-clave input[type=email]', email);
    escribir('app-paso-clave input[name=password]', clave);
    elemento<HTMLFormElement>('app-paso-clave form').dispatchEvent(new Event('submit'));
  }

  // ------------------------------------------------------------------ arranque

  it('muestra el gimnasio del dominio, su bienvenida y el ingreso con correo y contraseña', async () => {
    await arrancar(null);

    expect(texto()).toContain('Gym Norte');
    expect(texto()).toContain('¡Bienvenido a Gym Norte!');
    expect(elemento('app-paso-clave input[type=email]')).toBeTruthy();
    expect(elemento('app-paso-clave input[type=password]')).toBeTruthy();
  });

  it('los campos le dicen al navegador que guarde la contraseña (autocomplete)', async () => {
    await arrancar(null);

    expect(elemento('app-paso-clave input[type=email]').getAttribute('autocomplete')).toBe(
      'username',
    );
    expect(elemento('app-paso-clave input[type=password]').getAttribute('autocomplete')).toBe(
      'current-password',
    );
  });

  it('en "/" muestra la página pública a lo ancho, sin el encabezado de las otras pantallas', async () => {
    await arrancar(null);
    await TestBed.inject(Router).navigateByUrl('/');
    await esperar();
    // Puede haber dos: la página pública y el tema que pidió /ingresar antes de navegar.
    const pedidos = http.match('/api/pagina');
    expect(pedidos.length).toBeGreaterThan(0);
    pedidos.forEach((p) =>
      p.flush({
        gimnasio: 'Gym Norte',
        tema: { logo: null, colorPrincipal: '#1D4ED8', colorSecundario: '#F59E0B' },
        bloques: [],
        publicada: false,
      }),
    );
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(elemento('app-vista-pagina')).toBeTruthy();
    expect(elemento('main.contenedor')).toBeNull();
  });

  it('si el dominio no es de ningún gimnasio, lo dice y no pide nada más', async () => {
    http.expectOne('/api/gimnasio').flush(null, { status: 404, statusText: 'Not Found' });
    await esperar();
    await fixture.whenStable();

    expect(texto()).toContain('Gimnasio no encontrado');
  });

  it('en el dominio del panel de la plataforma muestra el ingreso del panel, no el de un gimnasio', async () => {
    http.expectOne('/api/gimnasio').flush(null, { status: 401, statusText: 'Unauthorized' });
    await esperar();
    http.expectOne('/api/panel/sesion/csrf').flush(null);
    await esperar();
    // El bloque @defer del panel se descarga aparte: se espera hasta que el panel pida la sesión.
    let pedidos = http.match('/api/panel/sesion/yo');
    for (let i = 0; i < 20 && pedidos.length === 0; i++) {
      fixture.detectChanges();
      await fixture.whenStable();
      await esperar();
      pedidos = http.match('/api/panel/sesion/yo');
    }
    expect(pedidos.length).toBe(1);
    pedidos[0].flush(null, { status: 401, statusText: 'Unauthorized' });
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(texto()).toContain('Panel de la plataforma');
    expect(elemento('app-paso-clave')).toBeNull();
  });

  it('con una sesión abierta muestra al usuario en vez del formulario', async () => {
    await arrancar({ email: 'ana@correo.com', nombre: 'Ana', gimnasio: 'gym-norte' });

    expect(texto()).toContain('Ana');
    expect(elemento('form')).toBeNull();
  });

  it('el personal ve el acceso a recepción', async () => {
    await arrancar({
      email: 'r@correo.com',
      nombre: 'Rita',
      gimnasio: 'gym-norte',
      roles: ['RECEPCION'],
    });
    expect(texto()).toContain('Ir a recepción');
  });

  it('sin sesión, el ingreso va con el encabezado y el pie de la página del gimnasio', async () => {
    await arrancar(null);
    expect(elemento('app-marco-publico app-barra-publica')).toBeTruthy();
    expect(elemento('app-marco-publico app-pie-publico')).toBeTruthy();
    expect(elemento('app-marco-interno')).toBeNull();
  });

  it('adentro, el personal tiene el menú de la app con sus opciones (y no las que no le tocan)', async () => {
    await arrancar({
      email: 'r@correo.com',
      nombre: 'Rita Paz',
      gimnasio: 'gym-norte',
      roles: ['RECEPCION'],
    });
    const menu = elemento<HTMLElement>('app-marco-interno nav.menu-app');
    expect(menu).toBeTruthy();
    expect(menu.textContent).toContain('Recepción');
    expect(menu.textContent).toContain('Alumnos');
    expect(menu.textContent).not.toContain('Personal');
    expect(menu.textContent).toContain('RP'); // iniciales en el avatar
    expect(elemento('nav.pestanas')).toBeNull(); // el personal no tiene pestañas abajo
  });

  it('el alumno tiene pestañas abajo, como una app del celular', async () => {
    await arrancar({
      email: 'v@correo.com',
      nombre: 'Vale',
      gimnasio: 'gym-norte',
      roles: ['ALUMNO'],
    });
    const pestanas = elemento<HTMLElement>('nav.pestanas');
    expect(pestanas.textContent).toContain('Rutina');
    expect(pestanas.textContent).toContain('PIN');
  });

  it('pone los colores del gimnasio como variables en toda la app', async () => {
    await arrancar(null);
    await refrescar();
    const raiz = fixture.nativeElement as HTMLElement;
    expect(raiz.style.getPropertyValue('--color-principal')).toBe('#1D4ED8');
    expect(raiz.style.getPropertyValue('--texto-sobre-principal')).toBe('#FFFFFF');
    expect(raiz.getAttribute('data-modo')).toBe('CLARO');
  });

  it('el superadmin que entró con "Entrar a Gym X" ve un aviso de que tiene acceso total', async () => {
    await arrancar({
      email: 'yo@plataforma.com',
      nombre: 'Superadmin',
      gimnasio: 'gym-norte',
      roles: ['ADMINISTRADOR', 'SUPERADMIN'],
      soporte: true,
    });
    expect(texto()).toContain('Estás en Gym Norte como superadmin');
    expect(texto()).toContain('Ir a recepción');
  });

  it('el diseñador de la plataforma ve un aviso de que solo puede diseñar', async () => {
    await arrancar({
      email: 'd@x.com',
      nombre: 'Diseñador/a de la plataforma',
      gimnasio: 'gym-norte',
      roles: ['DISENADOR'],
      soporte: true,
    });
    expect(texto()).toContain('como diseñador/a de la plataforma');
    expect(texto()).not.toContain('acceso total');
  });

  it('un usuario normal no ve el aviso de superadmin', async () => {
    await arrancar({
      email: 'r@correo.com',
      nombre: 'Rita',
      gimnasio: 'gym-norte',
      roles: ['RECEPCION'],
    });
    expect(texto()).not.toContain('como superadmin');
  });

  it('el administrador ve el acceso a "Personal"; la recepción no', async () => {
    await arrancar({
      email: 'a@correo.com',
      nombre: 'Ada',
      gimnasio: 'gym-norte',
      roles: ['ADMINISTRADOR'],
    });
    expect(texto()).toContain('Personal');
  });

  it('el diseñador ve "Fotos de la página"; el administrador no', async () => {
    await arrancar({
      email: 'd@correo.com',
      nombre: 'Dani',
      gimnasio: 'gym-norte',
      roles: ['DISENADOR'],
    });
    expect(texto()).toContain('Fotos de la página');
    expect(texto()).toContain('Editar la página');
    expect(texto()).not.toContain('Personal');
  });

  it('el administrador del gimnasio no ve "Fotos de la página"', async () => {
    await arrancar({
      email: 'a@correo.com',
      nombre: 'Ada',
      gimnasio: 'gym-norte',
      roles: ['ADMINISTRADOR'],
    });
    expect(texto()).not.toContain('Fotos de la página');
  });

  it('la recepción no ve el acceso a "Personal"', async () => {
    await arrancar({
      email: 'r@correo.com',
      nombre: 'Rita',
      gimnasio: 'gym-norte',
      roles: ['RECEPCION'],
    });
    expect(texto()).not.toContain('Personal');
  });

  it('un alumno no ve el acceso a recepción', async () => {
    await arrancar({
      email: 'a@correo.com',
      nombre: 'Ana',
      gimnasio: 'gym-norte',
      roles: ['ALUMNO'],
    });
    expect(texto()).not.toContain('Ir a recepción');
  });

  // ---------------------------------------------------------- ingreso con contraseña

  it('al ingresar bien, renueva el token CSRF y muestra al usuario', async () => {
    await arrancar(null);
    ingresarCon('ana@correo.com', '1234');
    await esperar();

    const pedido = http.expectOne('/api/sesion/ingresar');
    expect(pedido.request.body).toEqual({ email: 'ana@correo.com', clave: '1234' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await completarIngreso();

    expect(texto()).toContain('Hola, Ana');
  });

  it('con credenciales inválidas muestra un mensaje genérico', async () => {
    await arrancar(null);
    ingresarCon('ana@correo.com', 'mala');
    await esperar();
    http.expectOne('/api/sesion/ingresar').flush(null, { status: 401, statusText: 'Unauthorized' });
    await refrescar();

    expect(texto()).toContain('Correo o contraseña incorrectos');
  });

  it('si hay demasiados intentos, muestra cuánto esperar (Retry-After)', async () => {
    await arrancar(null);
    ingresarCon('ana@correo.com', 'mala');
    await esperar();
    http.expectOne('/api/sesion/ingresar').flush(null, {
      status: 429,
      statusText: 'Too Many Requests',
      headers: { 'Retry-After': '90' },
    });
    await refrescar();

    expect(texto()).toContain('Demasiados intentos fallidos. Probá de nuevo en 2 minutos.');
    expect(texto()).not.toContain('No se pudo conectar');
  });

  it('la contraseña se puede mostrar para no equivocarse al tipear', async () => {
    await arrancar(null);
    boton('Mostrar contraseña').click();
    await refrescar();

    expect(elemento('app-paso-clave input[type=password]')).toBeNull();
    expect(texto()).toContain('Ocultar contraseña');
  });

  // --------------------------------------------------- olvidé mi contraseña

  /** Desde el ingreso: "Olvidé mi contraseña" → correo → Enviar código (responde el 202). */
  async function pedirCodigo(email: string): Promise<void> {
    await arrancar(null);
    escribir('app-paso-clave input[type=email]', email);
    boton('Olvidé mi contraseña').click();
    await refrescar();
    elemento<HTMLFormElement>('app-paso-olvide form').dispatchEvent(new Event('submit'));
    await esperar();
    const pedido = http.expectOne('/api/sesion/clave/olvide');
    expect(pedido.request.body).toEqual({ email });
    pedido.flush({ estado: 'ok' }, { status: 202, statusText: 'Accepted' });
    await refrescar();
  }

  function restablecerCon(codigo: string, clave: string): void {
    escribir('app-paso-restablecer input[formcontrolname=codigo]', codigo);
    escribir('app-paso-restablecer input[name=new-password]', clave);
    elemento<HTMLFormElement>('app-paso-restablecer form').dispatchEvent(new Event('submit'));
  }

  it('"Olvidé mi contraseña" lleva el correo ya escrito a la pantalla de recuperación', async () => {
    await arrancar(null);
    escribir('app-paso-clave input[type=email]', 'ana@correo.com');
    boton('Olvidé mi contraseña').click();
    await refrescar();

    expect(texto()).toContain('¿Olvidaste tu contraseña?');
    expect(elemento<HTMLInputElement>('app-paso-olvide input').value).toBe('ana@correo.com');
  });

  it('con el código del correo elige una contraseña nueva y queda adentro', async () => {
    await pedirCodigo('ana@correo.com');
    expect(texto()).toContain('Elegí una contraseña nueva');
    expect(
      elemento('app-paso-restablecer input[name=new-password]').getAttribute('autocomplete'),
    ).toBe('new-password');

    restablecerCon('482913', 'nueva');
    await esperar();
    const pedido = http.expectOne('/api/sesion/clave/restablecer');
    expect(pedido.request.body).toEqual({
      email: 'ana@correo.com',
      codigo: '482913',
      clave: 'nueva',
    });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await completarIngreso();

    expect(texto()).toContain('Hola, Ana');
  });

  it('con un código incorrecto lo dice y deja reintentar', async () => {
    await pedirCodigo('ana@correo.com');
    restablecerCon('000000', 'nueva');
    await esperar();
    http
      .expectOne('/api/sesion/clave/restablecer')
      .flush(null, { status: 401, statusText: 'Unauthorized' });
    await refrescar();

    expect(texto()).toContain('no es correcto o ya venció');
    expect(elemento('app-paso-restablecer form')).toBeTruthy();
  });

  it('si el backend rechaza la contraseña, muestra el motivo', async () => {
    await pedirCodigo('ana@correo.com');
    restablecerCon('482913', 'abcd');
    await esperar();
    http
      .expectOne('/api/sesion/clave/restablecer')
      .flush(
        { errores: ['clave: La contraseña debe tener entre 4 y 128 caracteres'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await refrescar();

    expect(texto()).toContain('La contraseña debe tener entre 4 y 128 caracteres');
  });

  it('una contraseña de menos de 4 caracteres no se puede enviar', async () => {
    await pedirCodigo('ana@correo.com');
    escribir('app-paso-restablecer input[formcontrolname=codigo]', '482913');
    escribir('app-paso-restablecer input[name=new-password]', '123');
    await refrescar();

    expect(boton('Cambiar contraseña').disabled).toBe(true);
  });

  it('el botón de reenviar arranca deshabilitado (hay que esperar un minuto)', async () => {
    await pedirCodigo('ana@correo.com');

    expect(boton('Reenviar código').disabled).toBe(true);
    expect(texto()).toMatch(/Reenviar código en \d+ s/);
  });

  it('"Volver a ingresar" vuelve a la pantalla de contraseña', async () => {
    await pedirCodigo('ana@correo.com');
    boton('Volver a ingresar').click();
    await refrescar();

    expect(elemento('app-paso-clave')).toBeTruthy();
  });
});

describe('textoDeEspera', () => {
  it('redondea hacia arriba y usa singular o plural', () => {
    expect(textoDeEspera(1)).toBe('1 segundo');
    expect(textoDeEspera(45)).toBe('45 segundos');
    expect(textoDeEspera(60)).toBe('1 minuto');
    expect(textoDeEspera(61)).toBe('2 minutos');
    expect(textoDeEspera(900)).toBe('15 minutos');
  });
});

describe('marcoPara', () => {
  it('la página y el kiosco tienen su propio marco; los formularios públicos, el público', () => {
    expect(marcoPara('/', true)).toBe('pagina');
    expect(marcoPara('/kiosco', false)).toBe('kiosco');
    expect(marcoPara('/inscripcion', true)).toBe('publico');
    expect(marcoPara('/postulacion', false)).toBe('publico');
  });

  it('sin sesión todo es público; con sesión, la app por dentro', () => {
    expect(marcoPara('/ingresar', false)).toBe('publico');
    expect(marcoPara('/ingresar', true)).toBe('interno');
    expect(marcoPara('/recepcion', true)).toBe('interno');
  });
});
