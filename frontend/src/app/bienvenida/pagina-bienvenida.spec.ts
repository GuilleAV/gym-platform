import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Location } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { PaginaBienvenida } from './pagina-bienvenida';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

describe('PaginaBienvenida (/bienvenida#t=...)', () => {
  let fixture: ComponentFixture<PaginaBienvenida>;
  let http: HttpTestingController;

  async function abrirCon(fragmento: string | null): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PaginaBienvenida],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { fragment: fragmento } } },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(Location).go('/bienvenida#' + (fragmento ?? ''));
    fixture = TestBed.createComponent(PaginaBienvenida);
    fixture.detectChanges();
    await esperar();
  }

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

  function escribirClave(valor: string): void {
    const input = elemento<HTMLInputElement>('input[name=new-password]');
    input.value = valor;
    input.dispatchEvent(new Event('input'));
  }

  async function abrirInvitacionValida(): Promise<void> {
    await abrirCon('t=TOKEN');
    const pedido = http.expectOne('/api/bienvenida/abrir');
    expect(pedido.request.body).toEqual({ token: 'TOKEN' });
    pedido.flush({ email: 'ana@gym-sur.com', nombre: 'Ana', gimnasio: 'Gym Sur' });
    await refrescar();
  }

  it('saluda por el nombre y borra el token de la barra de direcciones', async () => {
    await abrirInvitacionValida();

    expect(texto()).toContain('Hola, Ana');
    expect(texto()).toContain('Gym Sur');
    expect(TestBed.inject(Location).path(true)).toBe('/bienvenida');
  });

  it('le dice al navegador de qué cuenta es la contraseña nueva (para que la guarde)', async () => {
    await abrirInvitacionValida();

    const correo = elemento<HTMLInputElement>('input[autocomplete=username]');
    expect(correo.value).toBe('ana@gym-sur.com');
    expect(elemento('input[name=new-password]').getAttribute('autocomplete')).toBe('new-password');
  });

  it('no deja activar con menos de 4 caracteres', async () => {
    await abrirInvitacionValida();
    escribirClave('123');
    await refrescar();
    expect(boton('Activar mi cuenta').disabled).toBe(true);
    escribirClave('1234');
    await refrescar();
    expect(boton('Activar mi cuenta').disabled).toBe(false);
  });

  it('al activar manda el token y la contraseña, carga la sesión y va al inicio', async () => {
    await abrirInvitacionValida();
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    escribirClave('mi-clave');
    await refrescar();
    elemento<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    await esperar();

    const pedido = http.expectOne('/api/bienvenida/aceptar');
    expect(pedido.request.body).toEqual({ token: 'TOKEN', clave: 'mi-clave' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/sesion/csrf').flush(null);
    await esperar();
    http
      .expectOne('/api/sesion/actual')
      .flush({ email: 'ana@gym-sur.com', nombre: 'Ana', gimnasio: 'gym-sur' });
    await refrescar();

    expect(navegar).toHaveBeenCalledWith('/ingresar');
  });

  it('si el backend rechaza la contraseña, muestra el motivo', async () => {
    await abrirInvitacionValida();
    escribirClave('abcd');
    await refrescar();
    elemento<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne('/api/bienvenida/aceptar')
      .flush(
        { errores: ['clave: La contraseña debe tener entre 4 y 128 caracteres'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await refrescar();

    expect(texto()).toContain('La contraseña debe tener entre 4 y 128 caracteres');
  });

  it('una invitación vencida o usada lo dice', async () => {
    await abrirCon('t=VIEJO');
    http.expectOne('/api/bienvenida/abrir').flush(null, { status: 404, statusText: 'Not Found' });
    await refrescar();

    expect(texto()).toContain('La invitación no es válida o ya venció');
  });

  it('sin token no llama al backend', async () => {
    await abrirCon(null);
    await refrescar();

    expect(texto()).toContain('La invitación no es válida o ya venció');
  });
});
