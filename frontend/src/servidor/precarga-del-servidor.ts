import { request as pedirHttp } from 'node:http';
import { request as pedirHttps } from 'node:https';
import type { PaginaPublica } from '../app/pagina-publica/pagina.modelos';
import type { Gimnasio } from '../app/sesion/sesion.service';
import type { PrecargaDelServidor } from '../app/ssr/precarga';

/** Un pedido al backend que tarda más que esto se abandona: mejor mandar la página sin armar que hacer esperar. */
const ESPERA_MAXIMA_MS = 2000;
/** Ninguna respuesta de estos endpoints pesa tanto; si pesa más, algo anda mal. */
const TAMANO_MAXIMO = 2 * 1024 * 1024;
/** Un nombre de dominio con puerto opcional. Cualquier otra cosa en el Host no se reenvía. */
const HOST_VALIDO = /^[a-z0-9.-]{1,253}(:\d{1,5})?$/i;

/**
 * Trae del backend lo necesario para armar la página pública en el servidor (ver src/app/ssr/precarga.ts).
 *
 * - Va a una dirección interna fija (GYM_API_INTERNA), nunca a una que salga del pedido: un Host falso no puede
 *   mandar a este servidor a pedir otra cosa (SSRF).
 * - Reenvía el Host del visitante: el backend sabe de qué gimnasio se trata por el dominio, como siempre, y un
 *   dominio que no está en el catálogo responde 404.
 * - No reenvía cookies: solo pide datos públicos, iguales para todos. Así el HTML que arma no puede llevar
 *   datos de una persona, y se puede guardar en caché.
 *
 * Devuelve null si el dominio no es de un gimnasio (o es el panel) o si el backend no responde: en ese caso
 * Angular manda la página vacía y el navegador la arma como antes.
 */
export async function precargar(
  apiInterna: string,
  host: string | undefined,
  origen: string,
): Promise<PrecargaDelServidor | null> {
  if (!host || !HOST_VALIDO.test(host)) {
    return null;
  }
  const gimnasio = await pedirJson<Gimnasio>(apiInterna, '/api/gimnasio', host);
  if (!gimnasio) {
    return null;
  }
  const [bienvenida, pagina] = await Promise.all([
    pedirJson<{ mensaje: string }>(apiInterna, '/api/gimnasio/bienvenida', host),
    pedirJson<PaginaPublica>(apiInterna, '/api/pagina', host),
  ]);
  return { origen, gimnasio, bienvenida: bienvenida?.mensaje ?? '', pagina };
}

/**
 * GET con node:http (y no con fetch: el fetch de Node ignora el header Host, y sin él el backend no sabría de qué
 * gimnasio se trata). Cualquier problema termina en null, nunca en una excepción.
 */
function pedirJson<T>(base: string, ruta: string, host: string): Promise<T | null> {
  return new Promise((resolver) => {
    const url = new URL(ruta, base);
    const pedir = url.protocol === 'https:' ? pedirHttps : pedirHttp;
    const pedido = pedir(
      url,
      { headers: { host, accept: 'application/json' }, timeout: ESPERA_MAXIMA_MS },
      (respuesta) => {
        if (respuesta.statusCode !== 200) {
          respuesta.resume(); // descarta el cuerpo para liberar la conexión
          resolver(null);
          return;
        }
        const partes: Buffer[] = [];
        let tamano = 0;
        respuesta.on('data', (parte: Buffer) => {
          tamano += parte.length;
          if (tamano > TAMANO_MAXIMO) {
            pedido.destroy();
            resolver(null);
            return;
          }
          partes.push(parte);
        });
        respuesta.on('end', () => {
          try {
            resolver(JSON.parse(Buffer.concat(partes).toString('utf8')) as T);
          } catch {
            resolver(null);
          }
        });
        respuesta.on('error', () => resolver(null));
      },
    );
    pedido.on('timeout', () => pedido.destroy());
    pedido.on('error', (error: NodeJS.ErrnoException) => {
      // Sin datos del visitante en el log: solo qué endpoint falló y por qué.
      console.warn(`[ssr] el backend no respondió ${ruta}: ${error.code ?? error.message}`);
      resolver(null);
    });
    pedido.end();
  });
}
