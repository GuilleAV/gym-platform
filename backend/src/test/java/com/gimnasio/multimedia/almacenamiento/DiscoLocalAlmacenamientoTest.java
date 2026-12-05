package com.gimnasio.multimedia.almacenamiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Unitario: guardar y leer archivos en el disco, sin poder salirse de la carpeta raíz. */
class DiscoLocalAlmacenamientoTest {

    @TempDir Path raiz;

    @Test
    void guardaLeeMideYBorra() throws Exception {
        DiscoLocalAlmacenamiento disco = new DiscoLocalAlmacenamiento(raiz);
        disco.guardar("gym_001/media/abc/800.jpg", new byte[] {1, 2, 3});

        try (InputStream entrada = disco.leer("gym_001/media/abc/800.jpg")) {
            assertThat(entrada.readAllBytes()).containsExactly(1, 2, 3);
        }
        assertThat(disco.tamanio("gym_001/media/abc/800.jpg")).isEqualTo(3);
        disco.borrar("gym_001/media/abc/800.jpg");
        assertThat(Files.exists(raiz.resolve("gym_001/media/abc/800.jpg"))).isFalse();
        disco.borrar("gym_001/media/abc/800.jpg"); // borrar algo que no existe no falla
    }

    @Test
    void noDejaSalirseDeLaRaiz() throws Exception {
        DiscoLocalAlmacenamiento disco = new DiscoLocalAlmacenamiento(raiz);
        for (String clave : new String[] {"../afuera.jpg", "gym_001/../../afuera.jpg", "/etc/passwd", "gym_001\\x.jpg",
                "gym_001/media/a b.jpg", "", "gym_001"}) {
            assertThatThrownBy(() -> disco.guardar(clave, new byte[] {1})).as(clave).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(Files.exists(raiz.getParent().resolve("afuera.jpg"))).isFalse();
    }

    @Test
    void noDejaArchivosTemporalesSueltos() throws Exception {
        DiscoLocalAlmacenamiento disco = new DiscoLocalAlmacenamiento(raiz);
        disco.guardar("gym_001/media/abc/original.jpg", new byte[] {9});
        try (var archivos = Files.list(raiz.resolve("gym_001/media/abc"))) {
            assertThat(archivos.map(p -> p.getFileName().toString())).containsExactly("original.jpg");
        }
    }
}
