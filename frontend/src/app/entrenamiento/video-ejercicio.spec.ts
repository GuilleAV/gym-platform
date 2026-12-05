import { ComponentFixture, TestBed } from '@angular/core/testing';
import { VideoEjercicio } from './video-ejercicio';

describe('VideoEjercicio', () => {
  let fixture: ComponentFixture<VideoEjercicio>;
  const raiz = () => fixture.nativeElement as HTMLElement;

  beforeEach(() => {
    fixture = TestBed.createComponent(VideoEjercicio);
  });

  it('no carga el iframe hasta que se toca "Ver video", y lo carga sin cookies', async () => {
    fixture.componentRef.setInput('enlace', 'https://www.youtube.com/watch?v=aB3dE5fG7hI');
    fixture.componentRef.setInput('titulo', 'Sentadilla');
    fixture.detectChanges();
    expect(raiz().querySelector('iframe')).toBeNull();
    raiz().querySelector('button')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    const iframe = raiz().querySelector('iframe')!;
    expect(iframe.src).toBe('https://www.youtube-nocookie.com/embed/aB3dE5fG7hI');
    expect(iframe.title).toBe('Video: Sentadilla');
  });

  it('un enlace que no es un video nunca va a un iframe', () => {
    fixture.componentRef.setInput('enlace', 'https://otro-sitio.com/x');
    fixture.detectChanges();
    expect(raiz().querySelector('iframe')).toBeNull();
    expect(raiz().querySelector('button')).toBeNull();
    expect(raiz().querySelector('a')?.getAttribute('rel')).toContain('noopener');
  });

  it('sin enlace no muestra nada', () => {
    fixture.detectChanges();
    expect(raiz().textContent?.trim()).toBe('');
  });
});
