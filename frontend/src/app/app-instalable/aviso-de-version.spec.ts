import { TestBed } from '@angular/core/testing';
import { SwUpdate, VersionEvent } from '@angular/service-worker';
import { Subject } from 'rxjs';
import { AvisoDeVersion, RECARGAR } from './aviso-de-version';

describe('AvisoDeVersion', () => {
  const versiones = new Subject<VersionEvent>();
  const recargar = vi.fn();

  function crear(habilitado: boolean) {
    TestBed.configureTestingModule({
      imports: [AvisoDeVersion],
      providers: [
        { provide: SwUpdate, useValue: { isEnabled: habilitado, versionUpdates: versiones } },
        { provide: RECARGAR, useValue: recargar },
      ],
    });
    const fixture = TestBed.createComponent(AvisoDeVersion);
    fixture.detectChanges();
    return fixture;
  }

  it('cuando la versión nueva está lista, avisa y al tocar Actualizar recarga', () => {
    const fixture = crear(true);
    const raiz = fixture.nativeElement as HTMLElement;
    expect(raiz.textContent?.trim()).toBe('');
    versiones.next({ type: 'VERSION_DETECTED', version: { hash: 'b' } });
    fixture.detectChanges();
    expect(raiz.textContent?.trim()).toBe('');
    versiones.next({
      type: 'VERSION_READY',
      currentVersion: { hash: 'a' },
      latestVersion: { hash: 'b' },
    });
    fixture.detectChanges();
    expect(raiz.textContent).toContain('Hay una versión nueva');
    raiz.querySelector('button')!.click();
    expect(recargar).toHaveBeenCalled();
  });

  it('sin service worker (desarrollo) no hace nada', () => {
    const fixture = crear(false);
    versiones.next({
      type: 'VERSION_READY',
      currentVersion: { hash: 'a' },
      latestVersion: { hash: 'b' },
    });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent?.trim()).toBe('');
  });
});
