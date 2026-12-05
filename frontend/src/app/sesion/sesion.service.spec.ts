import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { PLATFORM_ID, Provider, REQUEST_CONTEXT, TransferState } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { GIMNASIO_INICIAL } from '../ssr/precarga';
import { SesionService } from './sesion.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));
const GYM = { slug: 'gym-norte', nombre: 'Gym Norte', zonaHoraria: 'America/Buenos_Aires' };

/** Cómo arranca la sesión cuando la página vino armada del servidor (SSR, paso 5D-2). */
describe('SesionService con SSR', () => {
  let http: HttpTestingController;

  function configurar(...extra: Provider[]): void {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), ...extra],
    });
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  it('en el navegador retoma el gimnasio que dejó el servidor y solo pregunta quién es el usuario', async () => {
    configurar();
    TestBed.inject(TransferState).set(GIMNASIO_INICIAL, { gimnasio: GYM, bienvenida: 'Hola' });

    const sesion = TestBed.inject(SesionService);
    // Listo desde el primer momento: el primer dibujo coincide con el del servidor.
    expect(sesion.estado()).toBe('listo');
    expect(sesion.gimnasio()?.nombre).toBe('Gym Norte');
    expect(TestBed.inject(TransferState).hasKey(GIMNASIO_INICIAL)).toBe(false);

    const carga = sesion.iniciar();
    await esperar();
    http.expectNone('/api/gimnasio');
    http.expectOne('/api/sesion/csrf').flush(null);
    await esperar();
    http
      .expectOne('/api/sesion/yo')
      .flush({ email: 'a@x.com', nombre: 'Ana', gimnasio: 'gym-norte' });
    await carga;
    expect(sesion.usuario()?.nombre).toBe('Ana');
  });

  it('en el servidor usa lo que trajo server.ts, no hace ningún pedido y lo deja para el navegador', async () => {
    configurar(
      { provide: PLATFORM_ID, useValue: 'server' },
      {
        provide: REQUEST_CONTEXT,
        useValue: {
          origen: 'https://gym-norte.com',
          gimnasio: GYM,
          bienvenida: 'Hola',
          pagina: null,
        },
      },
    );

    const sesion = TestBed.inject(SesionService);
    await sesion.iniciar();

    expect(sesion.estado()).toBe('listo');
    expect(sesion.bienvenida()).toBe('Hola');
    expect(sesion.usuario()).toBeNull(); // sin cookies, el servidor nunca sabe quién es
    expect(TestBed.inject(TransferState).get(GIMNASIO_INICIAL, null)?.gimnasio.nombre).toBe(
      'Gym Norte',
    );
    // http.verify() (afterEach) confirma que no hubo pedidos
  });

  it('en el servidor, sin datos (dominio desconocido o backend caído), queda "cargando" para el navegador', async () => {
    configurar(
      { provide: PLATFORM_ID, useValue: 'server' },
      { provide: REQUEST_CONTEXT, useValue: { raro: 1 } },
    );

    const sesion = TestBed.inject(SesionService);
    await sesion.iniciar();

    expect(sesion.estado()).toBe('cargando');
  });
});
