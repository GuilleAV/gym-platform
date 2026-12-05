package com.gimnasio.multimedia.imagen;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** Unitario: qué formato es un archivo (por sus bytes) y cómo está girada una foto de celular. */
class FormatoYOrientacionTest {

    @Test
    void reconoceJpegPngYWebpPorSusPrimerosBytes() throws Exception {
        assertThat(FormatoDeImagen.detectar(ImagenesDePrueba.jpeg(10, 10))).contains(FormatoDeImagen.JPEG);
        assertThat(FormatoDeImagen.detectar(ImagenesDePrueba.png(10, 10))).contains(FormatoDeImagen.PNG);
        byte[] webp = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII);
        assertThat(FormatoDeImagen.detectar(webp)).contains(FormatoDeImagen.WEBP);
    }

    @Test
    void unArchivoQueNoEsImagenNoSeReconoceAunqueSeLlameFotoJpg() {
        assertThat(FormatoDeImagen.detectar("<html><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(FormatoDeImagen.detectar(new byte[] {(byte) 0xFF})).isEmpty();
        assertThat(FormatoDeImagen.detectar(new byte[0])).isEmpty();
        assertThat(FormatoDeImagen.detectar(null)).isEmpty();
    }

    @Test
    void leeLaOrientacionExifDeUnaFotoDeCelular() throws Exception {
        for (int orientacion = 1; orientacion <= 8; orientacion++) {
            assertThat(OrientacionExif.de(ImagenesDePrueba.jpegConOrientacion(8, 4, orientacion))).isEqualTo(orientacion);
        }
    }

    @Test
    void sinExifEsNormal() throws Exception {
        assertThat(OrientacionExif.de(ImagenesDePrueba.jpeg(8, 4))).isEqualTo(OrientacionExif.NORMAL);
        assertThat(OrientacionExif.de(ImagenesDePrueba.png(8, 4))).isEqualTo(OrientacionExif.NORMAL);
    }

    @Test
    void conBytesRotosOAlAzarNuncaFallaNiLeeFueraDelArreglo() throws Exception {
        byte[] buena = ImagenesDePrueba.jpegConOrientacion(8, 4, 6);
        for (int corte = 0; corte < 60; corte++) { // la misma foto cortada en cada punto del encabezado
            byte[] cortada = java.util.Arrays.copyOf(buena, corte);
            assertThat(OrientacionExif.de(cortada)).isBetween(1, 8);
        }
        Random azar = new Random(42);
        for (int i = 0; i < 2000; i++) { // basura que empieza como un JPEG
            byte[] basura = new byte[azar.nextInt(200)];
            azar.nextBytes(basura);
            if (basura.length > 2) {
                basura[0] = (byte) 0xFF;
                basura[1] = (byte) 0xD8;
            }
            assertThat(OrientacionExif.de(basura)).isBetween(1, 8);
        }
    }
}
