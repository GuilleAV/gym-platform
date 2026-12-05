/**
 * Módulo <b>multimedia</b> (ADR-0004): guardar, procesar y servir fotos (y, más adelante, videos).
 *
 * <ul>
 *   <li>Se guarda la ORIGINAL (girada como corresponde, sin datos EXIF, máximo 4096 px) y versiones livianas de
 *       320, 800 y 1600 px. La página usa la que corresponde a cada pantalla.</li>
 *   <li>El procesamiento es en segundo plano, de a una foto por vez: subir responde enseguida.</li>
 *   <li>Los archivos se guardan a través de {@link com.gimnasio.multimedia.AlmacenamientoArchivos}: hoy en el disco,
 *       mañana en un almacenamiento S3 cambiando una sola clase. En la base se guardan claves, no rutas ni URLs.</li>
 *   <li>Una carpeta por gimnasio, armada siempre desde el gimnasio del contexto, nunca desde un dato del cliente.</li>
 * </ul>
 */
package com.gimnasio.multimedia;
