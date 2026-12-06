import { TestBed } from '@angular/core/testing';
import { InstalarApp } from './instalar-app';

describe('InstalarApp', () => {
  function crear() {
    const fixture = TestBed.createComponent(InstalarApp);
    fixture.detectChanges();
    return fixture;
  }

  it('cuando el navegador ofrece instalar, muestra el botón y abre el diálogo del sistema', async () => {
    const fixture = crear();
    const raiz = fixture.nativeElement as HTMLElement;
    expect(raiz.querySelector('button')).toBeNull();

    const prompt = vi.fn().mockResolvedValue(undefined);
    const evento = Object.assign(new Event('beforeinstallprompt', { cancelable: true }), {
      prompt,
      userChoice: Promise.resolve({ outcome: 'accepted' as const }),
    });
    window.dispatchEvent(evento);
    expect(evento.defaultPrevented).toBe(true);
    fixture.detectChanges();

    raiz.querySelector('button')!.click();
    await fixture.whenStable();
    expect(prompt).toHaveBeenCalled();
    fixture.detectChanges();
    expect(raiz.querySelector('button')).toBeNull(); // el pedido sirve una sola vez
  });

  it('en un iPhone explica cómo agregarla a inicio', () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(
      'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Safari/604.1',
    );
    const fixture = crear();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Agregar a inicio');
  });
});
