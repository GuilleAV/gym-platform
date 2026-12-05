/**
 * La misma regla que el backend (EnlaceDeVideo.java, ADR-0012 §5): de un enlace de YouTube o Vimeo saca la dirección
 * para incrustarlo SIN cookies de seguimiento (youtube-nocookie.com / Vimeo con dnt=1). Si no es un video de esos
 * sitios devuelve null. Los dos lados tienen tests con los mismos casos.
 *
 * Importante: el iframe solo se arma con lo que devuelve esta función (nunca con el texto que pegó alguien), así no
 * se puede incrustar otra página.
 */
const ID_YOUTUBE = /^[A-Za-z0-9_-]{11}$/;
const HOSTS_YOUTUBE = new Set(['youtube.com', 'www.youtube.com', 'm.youtube.com']);
const HOSTS_VIMEO = new Set(['vimeo.com', 'www.vimeo.com']);

export function incrustable(enlace: string | null | undefined): string | null {
  if (!enlace) return null;
  let url: URL;
  try {
    url = new URL(enlace.trim());
  } catch {
    return null;
  }
  if (url.protocol !== 'https:' || url.username || url.password || url.port) return null;
  const host = url.hostname.toLowerCase();
  const ruta = url.pathname;
  const youtube = (id: string | undefined) =>
    id && ID_YOUTUBE.test(id) ? `https://www.youtube-nocookie.com/embed/${id}` : null;
  const vimeo = (id: string | undefined) =>
    id ? `https://player.vimeo.com/video/${id}?dnt=1` : null;

  if (host === 'youtu.be') return youtube(/^\/([A-Za-z0-9_-]{11})\/?$/.exec(ruta)?.[1]);
  if (HOSTS_YOUTUBE.has(host)) {
    if (ruta === '/watch') return youtube(url.searchParams.get('v') ?? undefined);
    return youtube(/^\/(?:shorts|embed|live)\/([A-Za-z0-9_-]{11})\/?$/.exec(ruta)?.[1]);
  }
  if (HOSTS_VIMEO.has(host)) return vimeo(/^\/(\d{1,12})\/?$/.exec(ruta)?.[1]);
  if (host === 'player.vimeo.com') return vimeo(/^\/video\/(\d{1,12})\/?$/.exec(ruta)?.[1]);
  return null;
}
