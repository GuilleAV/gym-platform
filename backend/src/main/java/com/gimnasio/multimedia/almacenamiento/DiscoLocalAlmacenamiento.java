package com.gimnasio.multimedia.almacenamiento;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

import com.gimnasio.multimedia.AlmacenamientoArchivos;

/**
 * Los archivos en el disco del servidor (ADR-0004). La raíz va en un disco separado del sistema y de MySQL.
 *
 * <p><b>Seguridad:</b> la clave se valida con una lista blanca de caracteres, y la ruta final se comprueba que quede
 * ADENTRO de la raíz. Así una clave como {@code ../../etc/passwd} (path traversal) nunca llega al disco. Las claves las
 * arma el sistema (con UUID), nunca con el nombre de archivo que manda el usuario.</p>
 */
public class DiscoLocalAlmacenamiento implements AlmacenamientoArchivos {

    /** Carpetas y nombres con letras, números, guion, guion bajo y punto; sin "..", sin barras al principio. */
    private static final Pattern CLAVE = Pattern.compile("^[a-z0-9_]+(/[A-Za-z0-9_-]+(\\.[a-z0-9]+)?)+$");

    private final Path raiz;

    public DiscoLocalAlmacenamiento(Path raiz) throws IOException {
        this.raiz = Files.createDirectories(raiz).toRealPath();
    }

    @Override
    public void guardar(String clave, byte[] contenido) throws IOException {
        Path destino = resolver(clave);
        Files.createDirectories(destino.getParent());
        // Se escribe en un archivo temporal y después se mueve: si se corta la luz a mitad de camino, no queda un
        // archivo a medias con el nombre bueno.
        Path temporal = Files.createTempFile(destino.getParent(), ".subiendo-", ".tmp");
        try {
            Files.write(temporal, contenido);
            try {
                Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    @Override
    public InputStream leer(String clave) throws IOException {
        return Files.newInputStream(resolver(clave));
    }

    @Override
    public long tamanio(String clave) throws IOException {
        return Files.size(resolver(clave));
    }

    @Override
    public void borrar(String clave) throws IOException {
        Files.deleteIfExists(resolver(clave));
    }

    private Path resolver(String clave) {
        if (clave == null || !CLAVE.matcher(clave).matches()) {
            throw new IllegalArgumentException("Clave de archivo inválida");
        }
        Path ruta = raiz.resolve(clave).normalize();
        if (!ruta.startsWith(raiz)) {
            throw new IllegalArgumentException("Clave de archivo inválida");
        }
        return ruta;
    }
}
