import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SolicitudPendiente } from '../inscripcion-publica/inscripcion-publica.service';
import { BandejaSolicitudes } from './bandeja-solicitudes';

const esperar = () => new Promise((resolver) => setTimeout(resolver, 0));

const ANA: SolicitudPendiente = {
  id: 7,
  nombre: 'Ana',
  apellido: 'Pérez',
  email: 'ana@web.com',
  celular: '1155551234',
  fechaNacimiento: '1990-05-10',
  esMenor: false,
  confirmadaMs: 1,
};
const LEO: SolicitudPendiente = {
  ...ANA,
  id: 8,
  nombre: 'Leo',
  email: 'leo@web.com',
  esMenor: true,
};

describe('BandejaSolicitudes (recepción)', () => {
  let fixture: ComponentFixture<BandejaSolicitudes>;
  let http: HttpTestingController;
  let aprobadas: number;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BandejaSolicitudes],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BandejaSolicitudes);
    aprobadas = 0;
    fixture.componentInstance.aprobada.subscribe(() => aprobadas++);
    fixture.detectChanges();
    await esperar();
    http.expectOne('/api/inscripciones/solicitudes').flush([ANA, LEO]);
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

  it('muestra las solicitudes con sus datos y marca a los menores', () => {
    expect(texto()).toContain('Pérez, Ana');
    expect(texto()).toContain('ana@web.com');
    expect(texto()).toContain('10/05/1990');
    expect(raiz().querySelectorAll('.menor')).toHaveLength(1);
  });

  it('aprobar avisa que salió la invitación, recarga y le avisa a la recepción', async () => {
    botones('Aprobar')[0].click();
    await refrescar();
    http
      .expectOne('/api/inscripciones/solicitudes/7/aprobar')
      .flush({
        id: 1,
        alumnoId: 1,
        estado: 'FICHA_PENDIENTE',
        invitacionEnviada: true,
        esMenor: false,
      });
    await refrescar();
    http.expectOne('/api/inscripciones/solicitudes').flush([LEO]);
    await refrescar();
    expect(texto()).toContain('Aprobada: le mandamos a Ana Pérez la invitación');
    expect(texto()).not.toContain('ana@web.com');
    expect(aprobadas).toBe(1);
  });

  it('si el correo ya está registrado, muestra el motivo y no avisa aprobación', async () => {
    botones('Aprobar')[0].click();
    await refrescar();
    http
      .expectOne('/api/inscripciones/solicitudes/7/aprobar')
      .flush({ error: 'Ese correo ya está registrado' }, { status: 409, statusText: 'Conflict' });
    await refrescar();
    http.expectOne('/api/inscripciones/solicitudes').flush([ANA, LEO]);
    await refrescar();
    expect(texto()).toContain('Ese correo ya está registrado');
    expect(aprobadas).toBe(0);
  });

  it('rechazar pide confirmar, manda el motivo (interno) y recarga', async () => {
    botones('Rechazar')[0].click();
    await refrescar();
    expect(texto()).toContain('queda interno');
    const motivo = raiz().querySelector<HTMLInputElement>('input')!;
    motivo.value = 'datos falsos';
    botones('Sí, rechazar')[0].click();
    await refrescar();
    const pedido = http.expectOne('/api/inscripciones/solicitudes/7/rechazar');
    expect(pedido.request.body).toEqual({ motivo: 'datos falsos' });
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    await refrescar();
    http.expectOne('/api/inscripciones/solicitudes').flush([LEO]);
    await refrescar();
    expect(texto()).toContain('Rechazada. A Ana le llega un correo genérico.');
  });
});
