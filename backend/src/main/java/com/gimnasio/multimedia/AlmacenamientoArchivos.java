package com.gimnasio.multimedia;

import java.io.IOException;
import java.io.InputStream;

/**
 * Dónde viven los archivos (ADR-0004). El resto del sistema solo conoce esta interfaz.
 *
 * <p>Una <b>clave</b> es un nombre lógico como {@code gym_001/media/<uuid>/800.jpg}: no es una ruta del disco ni una
 * URL. Así, pasar del disco local a un almacenamiento S3 es escribir otra implementación y copiar los archivos con las
 * mismas claves; las tablas no se tocan.</p>
 */
public interface AlmacenamientoArchivos {

    /** Guarda (o reemplaza) el contenido de la clave. Si falla a mitad de camino, no deja un archivo a medias. */
    void guardar(String clave, byte[] contenido) throws IOException;

    /** Abre el contenido de la clave para leerlo. Quien lo abre, lo cierra. */
    InputStream leer(String clave) throws IOException;

    /** Tamaño en bytes. */
    long tamanio(String clave) throws IOException;

    /** Borra la clave si existe (no falla si no existe). */
    void borrar(String clave) throws IOException;
}
