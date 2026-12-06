import {
  AngularNodeAppEngine,
  createNodeRequestHandler,
  isMainModule,
  writeResponseToNodeResponse,
} from '@angular/ssr/node';
import express from 'express';
import { join } from 'node:path';
import { precargar } from './servidor/precarga-del-servidor';

/**
 * El servidor Node de la página pública (SSR, ADR-0009 paso 5D-2).
 *
 * Arma en el servidor solo "/" (ver app.routes.server.ts); el resto de las rutas devuelve la página vacía de
 * siempre y Angular trabaja en el navegador. La API (/api/**) no pasa por acá: en producción el proxy de
 * adelante (Caddy o nginx) la manda directo a Spring Boot, y en tu PC lo hace el proxy de `ng serve`.
 *
 * Variables de entorno:
 * - PORT: puerto de este servidor (4000 por defecto).
 * - GYM_API_INTERNA: dónde está el backend visto desde acá (http://127.0.0.1:8080 por defecto).
 * - GYM_PROXY_CONFIABLE: de quién aceptar X-Forwarded-Proto (por defecto, solo de la misma máquina).
 */
const API_INTERNA = process.env['GYM_API_INTERNA'] ?? 'http://127.0.0.1:8080';
const browserDistFolder = join(import.meta.dirname, '../browser');

const app = express();
app.disable('x-powered-by'); // no anunciar qué servidor es
// req.protocol (http o https) sale de X-Forwarded-Proto solo si lo manda el proxy de adelante.
app.set('trust proxy', process.env['GYM_PROXY_CONFIABLE'] ?? 'loopback');

/**
 * allowedHosts '*': Angular, por defecto, rechaza los dominios que no conoce para evitar SSRF. Acá los dominios
 * son los de los gimnasios (N, y pueden ser propios: gym-norte.com) y viven en el catálogo, no en un archivo.
 * El control lo hacen otras capas: la app no hace pedidos HTTP en el servidor, la precarga va a una dirección
 * interna fija y el backend responde 404 a un dominio que no es de ningún gimnasio (y entonces no se arma nada).
 */
const angularApp = new AngularNodeAppEngine({ allowedHosts: ['*'] });

/**
 * Los archivos que el service worker usa para saber si hay versión nueva (ADR-0015). NO llevan hash en el nombre:
 * si el navegador los guardara un año, el celular nunca se enteraría de una actualización.
 */
const SIN_CACHE = new Set([
  'ngsw-worker.js',
  'ngsw.json',
  'safety-worker.js',
  'worker-basic.min.js',
]);

/** Los archivos del build (JS, CSS, íconos): llevan un hash en el nombre, así que se guardan en caché un año. */
app.use(
  express.static(browserDistFolder, {
    maxAge: '1y',
    index: false,
    redirect: false,
    setHeaders: (res, ruta) => {
      if (SIN_CACHE.has(ruta.split(/[\\/]/).pop() ?? '')) {
        res.setHeader('Cache-Control', 'no-cache');
      }
    },
  }),
);

app.use(async (req, res, next) => {
  try {
    const contexto =
      req.path === '/'
        ? await precargar(API_INTERNA, req.headers.host, `${req.protocol}://${req.headers.host}`)
        : null;
    const respuesta = await angularApp.handle(req, contexto ?? undefined);
    if (respuesta) {
      await writeResponseToNodeResponse(respuesta, res);
    } else {
      next();
    }
  } catch (error) {
    next(error);
  }
});

if (isMainModule(import.meta.url) || process.env['pm_id']) {
  const port = process.env['PORT'] || 4000;
  app.listen(port, (error) => {
    if (error) {
      throw error;
    }
    console.log(`Servidor de la página pública escuchando en http://localhost:${port}`);
  });
}

/** Lo usa la CLI de Angular: `ng serve` también arma "/" en el servidor con este mismo código. */
export const reqHandler = createNodeRequestHandler(app);
