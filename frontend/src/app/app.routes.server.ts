import { RenderMode, ServerRoute } from '@angular/ssr';

/**
 * Qué se arma en el servidor (ADR-0009, paso 5D-2).
 *
 * Solo la página pública ("/"): es la que leen Google y WhatsApp, y es igual para todos los visitantes. Todo lo
 * demás (ingresar, recepción, el editor, el panel…) depende de quién sos y se sigue armando en el navegador:
 * el servidor manda la página vacía y Angular hace el resto, como antes.
 */
export const serverRoutes: ServerRoute[] = [
  { path: '', renderMode: RenderMode.Server },
  { path: '**', renderMode: RenderMode.Client },
];
