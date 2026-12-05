import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaginaPersonal } from './pagina-personal';
import { Personal } from './personal.service';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const ROLES = [
  { codigo: 'ADMINISTRADOR', nombre: 'Administrador del gimnasio' },
  { codigo: 'RECEPCION', nombre: 'Recepción / caja' },
  { codigo: 'PROFESOR', nombre: 'Profesor' },
];

function personal(): Personal {
  return {
    roles: ROLES,
    miembros: [
      {
        id: 1,
        email: 'admin@gym.com',
        nombre: 'Admin',
        estado: 'ACTIVO',
        roles: ['ADMINISTRADOR'],
        invitacion: 'ACEPTADA',
      },
      {
        id: 2,
        email: 'rita@gym.com',
        nombre: 'Rita',
        estado: 'INVITADO',
        roles: ['RECEPCION'],
        invitacion: 'VENCIDA',
      },
    ],
  };
}

describe('PaginaPersonal (/personal)', () => {
  let fixture: ComponentFixture<PaginaPersonal>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaginaPersonal],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PaginaPersonal);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/personal').flush(personal());
    await refrescar();
  });

  afterEach(() => http.verify());

  const texto = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const elemento = <T extends Element>(s: string) =>
    (fixture.nativeElement as HTMLElement).querySelector(s) as T;
  const botones = (t: string) =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).filter((b) =>
      (b.textContent ?? '').includes(t),
    );

  async function refrescar(): Promise<void> {
    await esperar();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function escribir(selector: string, valor: string): void {
    const campo = elemento<HTMLInputElement | HTMLSelectElement>(selector);
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
  }

  it('muestra al personal con el nombre de su rol y el estado de la invitación', () => {
    expect(texto()).toContain('Rita');
    expect(texto()).toContain('Recepción / caja');
    expect(texto()).toContain('Vencida');
    expect(texto()).toContain('Aceptada');
  });

  it('solo ofrece reenviar a quien todavía no aceptó', () => {
    expect(botones('Reenviar').length).toBe(1);
  });

  it('el desplegable de roles sale del backend', () => {
    const opciones = Array.from(elemento<HTMLSelectElement>('select').options).map((o) =>
      o.text.trim(),
    );
    expect(opciones).toEqual([
      'Elegí un rol',
      'Administrador del gimnasio',
      'Recepción / caja',
      'Profesor',
    ]);
  });

  it('invitar manda el pedido, avisa y refresca la lista', async () => {
    escribir('input[name=nombre]', 'Pablo');
    escribir('input[name=email]', 'pablo@gym.com');
    escribir('select', 'PROFESOR');
    await refrescar();
    elemento<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    await esperar();

    const pedido = http.expectOne('/api/personal/invitar');
    expect(pedido.request.body).toEqual({
      email: 'pablo@gym.com',
      nombre: 'Pablo',
      rol: 'PROFESOR',
    });
    pedido.flush({ invitacionEnviada: true }, { status: 201, statusText: 'Created' });
    await esperar();
    http.expectOne('/api/personal').flush(personal());
    await refrescar();

    expect(texto()).toContain('Listo: le mandamos la invitación a pablo@gym.com');
  });

  it('si el correo ya tiene cuenta, muestra el motivo sin el nombre del campo', async () => {
    escribir('input[name=nombre]', 'Otra');
    escribir('input[name=email]', 'admin@gym.com');
    escribir('select', 'RECEPCION');
    await refrescar();
    elemento<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    await esperar();
    http
      .expectOne('/api/personal/invitar')
      .flush(
        { errores: ['email: El correo ya tiene una cuenta en este gimnasio'] },
        { status: 409, statusText: 'Conflict' },
      );
    await refrescar();

    expect(texto()).toContain('El correo ya tiene una cuenta en este gimnasio');
    expect(texto()).not.toContain('email:');
  });

  it('sin rol elegido no se puede invitar', async () => {
    escribir('input[name=nombre]', 'Pablo');
    escribir('input[name=email]', 'pablo@gym.com');
    await refrescar();

    expect(botones('Invitar')[0].disabled).toBe(true);
  });

  it('reenviar avisa y refresca; si hay que esperar, lo dice', async () => {
    botones('Reenviar')[0].click();
    await esperar();
    http
      .expectOne('/api/personal/2/reenviar')
      .flush(null, { status: 204, statusText: 'No Content' });
    await esperar();
    http.expectOne('/api/personal').flush(personal());
    await refrescar();
    expect(texto()).toContain('Le reenviamos la invitación a rita@gym.com');

    botones('Reenviar')[0].click();
    await esperar();
    http
      .expectOne('/api/personal/2/reenviar')
      .flush(null, { status: 429, statusText: 'Too Many Requests' });
    await refrescar();
    expect(texto()).toContain('Esperá un minuto');
  });
});
