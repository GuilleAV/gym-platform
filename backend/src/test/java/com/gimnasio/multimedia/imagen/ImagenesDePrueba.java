package com.gimnasio.multimedia.imagen;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

/** Fotos armadas en el momento para los tests (sin archivos binarios en el repo). */
public final class ImagenesDePrueba {

    private ImagenesDePrueba() {
    }

    /** Una imagen de ancho × alto: mitad izquierda ROJA y mitad derecha AZUL (para comprobar giros). */
    public static BufferedImage dosMitades(int ancho, int alto, int tipo) {
        BufferedImage imagen = new BufferedImage(ancho, alto, tipo);
        Graphics2D g = imagen.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, ancho / 2, alto);
        g.setColor(Color.BLUE);
        g.fillRect(ancho / 2, 0, ancho - ancho / 2, alto);
        g.dispose();
        return imagen;
    }

    public static byte[] jpeg(int ancho, int alto) throws IOException {
        return codificar(dosMitades(ancho, alto, BufferedImage.TYPE_INT_RGB), "jpeg");
    }

    public static byte[] png(int ancho, int alto) throws IOException {
        return codificar(dosMitades(ancho, alto, BufferedImage.TYPE_INT_RGB), "png");
    }

    /** Un PNG con el fondo transparente y un cuadrado opaco en el medio (como un logo). */
    public static byte[] pngTransparente(int ancho, int alto) throws IOException {
        BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = imagen.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(ancho / 4, alto / 4, ancho / 2, alto / 2);
        g.dispose();
        return codificar(imagen, "png");
    }

    /** Un JPEG con un segmento EXIF que dice "orientación = {@code orientacion}" (como los de celular). */
    public static byte[] jpegConOrientacion(int ancho, int alto, int orientacion) throws IOException {
        byte[] jpeg = jpeg(ancho, alto);
        byte[] tiff = {
            'M', 'M', 0, 42, 0, 0, 0, 8,            // big-endian, "42", el directorio empieza en el byte 8
            0, 1,                                   // una entrada
            0x01, 0x12, 0, 3, 0, 0, 0, 1,           // etiqueta 0x0112 (orientación), tipo SHORT, 1 valor
            0, (byte) orientacion, 0, 0,            // el valor
            0, 0, 0, 0                              // no hay otro directorio
        };
        byte[] exif = new byte[6 + tiff.length];
        System.arraycopy(new byte[] {'E', 'x', 'i', 'f', 0, 0}, 0, exif, 0, 6);
        System.arraycopy(tiff, 0, exif, 6, tiff.length);
        int largo = exif.length + 2;
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        salida.write(jpeg, 0, 2);                                       // FF D8
        salida.write(new byte[] {(byte) 0xFF, (byte) 0xE1, (byte) (largo >> 8), (byte) largo}); // APP1
        salida.write(exif);
        salida.write(jpeg, 2, jpeg.length - 2);
        return salida.toByteArray();
    }

    private static byte[] codificar(BufferedImage imagen, String formato) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        ImageIO.write(imagen, formato, salida);
        return salida.toByteArray();
    }
}
