/**
 * Módulo <b>pagina</b>: la página pública de cada gimnasio (ADR-0009).
 *
 * <ul>
 *   <li>El contenido es una lista de {@link com.gimnasio.pagina.Bloque bloques} de un catálogo cerrado (nunca HTML
 *       libre), con borrador, publicar e historial.</li>
 *   <li>El tema (logo y colores) va aparte: solo lo cambia el superadmin.</li>
 *   <li>La versión publicada se guarda en memoria por gimnasio: es igual para todos los visitantes.</li>
 * </ul>
 */
package com.gimnasio.pagina;
