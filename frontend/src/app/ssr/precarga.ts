import { makeStateKey } from '@angular/core';
import type { PaginaPublica } from '../pagina-publica/pagina.modelos';
import type { Gimnasio } from '../sesion/sesion.service';

/**
 * Lo que el servidor Node (src/server.ts) le pasa a Angular para armar la página pública en el servidor (SSR,
 * paso 5D-2 del ADR-0009).
 *
 * ¿Por qué no lo pide Angular mismo con HttpClient? Porque en el servidor no hay navegador: el pedido saldría
 * desde Node, sin el dominio del gimnasio (el fetch de Node ignora el header Host) y con el riesgo de que un
 * Host falso lo mande a cualquier lado (SSRF). Lo pide server.ts, a una dirección interna fija y con el Host del
 * visitante, y Angular solo lo lee. Así la app, en el servidor, no hace ningún pedido HTTP.
 *
 * Son datos públicos (los mismos que ve cualquiera): server.ts nunca reenvía las cookies del visitante.
 */
export interface PrecargaDelServidor {
  /** Esquema + dominio del visitante (https://gym-norte.com), para las direcciones absolutas de Open Graph. */
  origen: string;
  gimnasio: Gimnasio;
  bienvenida: string;
  /** null si la página no se pudo traer: el navegador la vuelve a pedir. */
  pagina: PaginaPublica | null;
}

/**
 * Claves de TransferState: lo que el servidor usó para dibujar viaja dentro del HTML (un <script> con JSON que
 * Angular escapa) y el navegador lo retoma sin volver a pedirlo. Así su primer dibujo es idéntico al del
 * servidor, que es lo que exige la hidratación.
 */
export const GIMNASIO_INICIAL = makeStateKey<{ gimnasio: Gimnasio; bienvenida: string }>(
  'gym.gimnasio',
);
export const PAGINA_INICIAL = makeStateKey<PaginaPublica>('gym.pagina');

/** Valida la forma del contexto (viene de otro programa: no se confía a ciegas en su tipo). */
export function leerPrecarga(contexto: unknown): PrecargaDelServidor | null {
  if (typeof contexto !== 'object' || contexto === null) {
    return null;
  }
  const c = contexto as Partial<PrecargaDelServidor>;
  if (typeof c.origen !== 'string' || typeof c.gimnasio?.nombre !== 'string') {
    return null;
  }
  return {
    origen: c.origen,
    gimnasio: c.gimnasio,
    bienvenida: typeof c.bienvenida === 'string' ? c.bienvenida : '',
    pagina: c.pagina ?? null,
  };
}
