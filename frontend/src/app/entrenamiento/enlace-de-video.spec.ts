import { incrustable } from './enlace-de-video';

/** Los mismos casos que EnlaceDeVideoTest.java: front y back tienen que opinar igual. */
describe('incrustable (enlaces de video)', () => {
  const YT = 'https://www.youtube-nocookie.com/embed/aB3dE5fG7hI';
  const VIMEO = 'https://player.vimeo.com/video/76979871?dnt=1';

  it.each([
    ['https://www.youtube.com/watch?v=aB3dE5fG7hI', YT],
    ['https://youtube.com/watch?t=10&v=aB3dE5fG7hI', YT],
    ['https://m.youtube.com/watch?v=aB3dE5fG7hI', YT],
    ['https://youtu.be/aB3dE5fG7hI', YT],
    ['https://youtu.be/aB3dE5fG7hI?si=xyz', YT],
    ['https://www.youtube.com/shorts/aB3dE5fG7hI', YT],
    ['https://www.youtube.com/embed/aB3dE5fG7hI', YT],
    [' https://youtu.be/aB3dE5fG7hI ', YT],
    ['https://vimeo.com/76979871', VIMEO],
    ['https://player.vimeo.com/video/76979871', VIMEO],
  ])('%s → sin cookies', (enlace, esperado) => {
    expect(incrustable(enlace)).toBe(esperado);
  });

  it.each([
    'http://www.youtube.com/watch?v=aB3dE5fG7hI',
    'https://youtube.com.malicioso.com/watch?v=aB3dE5fG7hI',
    'https://usuario@youtube.com/watch?v=aB3dE5fG7hI',
    'https://www.youtube.com:8443/watch?v=aB3dE5fG7hI',
    'https://otro-sitio.com/video.mp4',
    'https://www.youtube.com/@canal',
    'https://www.youtube.com/watch?v=corto',
    'https://www.youtube.com/results?search_query=sentadilla',
    'https://vimeo.com/canal/abc',
    'javascript:alert(1)',
    '',
    null,
  ])('%s → no se incrusta', (enlace) => {
    expect(incrustable(enlace)).toBeNull();
  });
});
