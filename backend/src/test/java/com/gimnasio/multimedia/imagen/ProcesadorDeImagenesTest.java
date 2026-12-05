package com.gimnasio.multimedia.imagen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/** Unitario: de la foto subida a la original limpia y sus versiones livianas. */
class ProcesadorDeImagenesTest {

    private static final long MAXIMO = 50_000_000;

    @Test
    void generaLaOriginalYTresVersionesEnJpegSinAgrandar() throws Exception {
        List<ProcesadorDeImagenes.ImagenCodificada> salida = ProcesadorDeImagenes.procesar(ImagenesDePrueba.jpeg(2000, 1000), MAXIMO);

        assertThat(salida).extracting(ProcesadorDeImagenes.ImagenCodificada::nombre)
                .containsExactly("original", "320", "800", "1600");
        assertThat(salida).allMatch(i -> i.tipoContenido().equals("image/jpeg"));
        assertThat(salida.get(0).ancho()).isEqualTo(2000);
        assertThat(salida.get(1).ancho()).isEqualTo(320);
        assertThat(salida.get(1).alto()).isEqualTo(160);
        assertThat(salida.get(2).ancho()).isEqualTo(800);
        assertThat(salida.get(3).ancho()).isEqualTo(1600);
        assertThat(salida.get(1).bytes().length).as("la miniatura pesa mucho menos").isLessThan(salida.get(0).bytes().length);
    }

    @Test
    void unaFotoChicaNoSeAgranda() throws Exception {
        List<ProcesadorDeImagenes.ImagenCodificada> salida = ProcesadorDeImagenes.procesar(ImagenesDePrueba.png(300, 200), MAXIMO);
        assertThat(salida).allMatch(i -> i.ancho() == 300 && i.alto() == 200);
    }

    @Test
    void laOriginalSeAchicaA4096DeLadoComoMaximo() throws Exception {
        List<ProcesadorDeImagenes.ImagenCodificada> salida = ProcesadorDeImagenes.procesar(ImagenesDePrueba.jpeg(5000, 2500), MAXIMO);
        assertThat(salida.get(0).ancho()).isEqualTo(4096);
        assertThat(salida.get(0).alto()).isEqualTo(2048);
    }

    @Test
    void unaFotoDeCelularVerticalQuedaDerechaYSinExif() throws Exception {
        // Foto "acostada" de 80×40 (rojo a la izquierda) con la marca "girala 90° a la derecha".
        byte[] celular = ImagenesDePrueba.jpegConOrientacion(80, 40, 6);

        ProcesadorDeImagenes.ImagenCodificada original = ProcesadorDeImagenes.procesar(celular, MAXIMO).getFirst();

        assertThat(original.ancho()).as("quedó vertical").isEqualTo(40);
        assertThat(original.alto()).isEqualTo(80);
        BufferedImage imagen = ImageIO.read(new ByteArrayInputStream(original.bytes()));
        assertThat(esRojo(imagen.getRGB(20, 10))).as("lo que era la izquierda ahora está arriba").isTrue();
        assertThat(esAzul(imagen.getRGB(20, 70))).isTrue();
        assertThat(OrientacionExif.de(original.bytes())).as("se fueron los datos EXIF").isEqualTo(OrientacionExif.NORMAL);
    }

    @Test
    void lasOchoOrientacionesDejanLaImagenConElTamanioCorrecto() {
        BufferedImage imagen = ImagenesDePrueba.dosMitades(6, 2, BufferedImage.TYPE_INT_RGB);
        for (int o = 1; o <= 8; o++) {
            BufferedImage girada = ProcesadorDeImagenes.orientar(imagen, o);
            assertThat(girada.getWidth()).as("orientación %d", o).isEqualTo(o >= 5 ? 2 : 6);
        }
        // 3 = 180°: el rojo pasa a la derecha. 8 = 90° a la izquierda: el rojo pasa abajo.
        assertThat(esRojo(ProcesadorDeImagenes.orientar(imagen, 3).getRGB(5, 0))).isTrue();
        assertThat(esRojo(ProcesadorDeImagenes.orientar(imagen, 8).getRGB(0, 5))).isTrue();
    }

    @Test
    void unLogoConFondoTransparenteSeGuardaEnPngYConservaLaTransparencia() throws Exception {
        List<ProcesadorDeImagenes.ImagenCodificada> salida = ProcesadorDeImagenes.procesar(ImagenesDePrueba.pngTransparente(400, 400), MAXIMO);
        assertThat(salida).allMatch(i -> i.tipoContenido().equals("image/png"));
        BufferedImage logo = ImageIO.read(new ByteArrayInputStream(salida.get(1).bytes()));
        assertThat(logo.getRGB(0, 0) >>> 24).as("la esquina sigue transparente").isZero();
    }

    @Test
    void unPngOpacoSeGuardaEnJpegQuePesaMenos() throws Exception {
        assertThat(ProcesadorDeImagenes.procesar(ImagenesDePrueba.png(400, 300), MAXIMO))
                .allMatch(i -> i.tipoContenido().equals("image/jpeg"));
    }

    @Test
    void rechazaUnaImagenConDemasiadosPixelesSinAbrirla() throws Exception {
        assertThatThrownBy(() -> ProcesadorDeImagenes.procesar(ImagenesDePrueba.png(1000, 1000), 999_999))
                .isInstanceOf(ImagenInvalida.class).hasMessageContaining("píxeles");
    }

    @Test
    void rechazaUnArchivoDaniado() throws Exception {
        byte[] cortado = java.util.Arrays.copyOf(ImagenesDePrueba.jpeg(100, 100), 40);
        assertThatThrownBy(() -> ProcesadorDeImagenes.procesar(cortado, MAXIMO)).isInstanceOf(ImagenInvalida.class);
        assertThatThrownBy(() -> ProcesadorDeImagenes.dimensiones("no soy una imagen".getBytes()))
                .isInstanceOf(ImagenInvalida.class);
    }

    private static boolean esRojo(int rgb) {
        return ((rgb >> 16) & 0xFF) > 200 && (rgb & 0xFF) < 60;
    }

    private static boolean esAzul(int rgb) {
        return (rgb & 0xFF) > 200 && ((rgb >> 16) & 0xFF) < 60;
    }
}
