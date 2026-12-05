package com.gimnasio.multimedia.imagen;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * Convierte una foto subida en la original "limpia" y sus versiones livianas (ADR-0004). Sin base ni disco: entra un
 * arreglo de bytes y salen otros, así se prueba con tests unitarios.
 *
 * <ol>
 *   <li>Lee el tamaño SIN abrir la imagen entera: si tiene más píxeles que el máximo, la rechaza antes de ocupar
 *       memoria (una imagen "bomba" de 1 MB puede ocupar gigas al abrirse).</li>
 *   <li>La gira según el EXIF (fotos de celular) y la pasa a un formato estándar (RGB, o RGB con transparencia).</li>
 *   <li>Original: máximo {@value #LADO_MAXIMO_ORIGINAL} px de lado. Versiones: 320, 800 y 1600 px (nunca se agranda una
 *       foto chica).</li>
 *   <li>Vuelve a codificar todo: así se van los datos EXIF (GPS, modelo del celular) y cualquier contenido escondido.
 *       JPEG para fotos; PNG si tiene partes transparentes (un logo), porque JPEG no tiene transparencia.</li>
 * </ol>
 */
public final class ProcesadorDeImagenes {

    public static final int LADO_MAXIMO_ORIGINAL = 4096;
    public static final List<Integer> VERSIONES = List.of(320, 800, 1600);
    /** Calidad JPEG: 0,82 es casi imposible de distinguir del original y pesa mucho menos. */
    private static final float CALIDAD_JPEG = 0.82f;

    public record Dimensiones(int ancho, int alto) {
    }

    /** Una imagen lista para guardar. {@code nombre}: "original", "320", "800" o "1600". */
    public record ImagenCodificada(String nombre, byte[] bytes, String tipoContenido, String extension, int ancho,
            int alto) {
    }

    private ProcesadorDeImagenes() {
    }

    /** El tamaño de la imagen, leyendo solo el encabezado. */
    public static Dimensiones dimensiones(byte[] bytes) throws ImagenInvalida {
        try (ImageInputStream entrada = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader lector = lector(entrada);
            try {
                return new Dimensiones(lector.getWidth(0), lector.getHeight(0));
            } finally {
                lector.dispose();
            }
        } catch (IOException | RuntimeException e) {
            throw new ImagenInvalida("No se pudo leer la imagen: puede estar dañada");
        }
    }

    /** La original y sus versiones, en ese orden. */
    public static List<ImagenCodificada> procesar(byte[] bytes, long pixelesMaximos) throws ImagenInvalida {
        BufferedImage imagen = leer(bytes, pixelesMaximos);
        if (FormatoDeImagen.detectar(bytes).orElse(null) == FormatoDeImagen.JPEG) {
            imagen = orientar(imagen, OrientacionExif.de(bytes));
        }
        BufferedImage original = escalar(imagen, LADO_MAXIMO_ORIGINAL);
        // La transparencia se mira en una versión chica: es igual de fiel y mucho más rápido que recorrer 16 millones de píxeles.
        boolean transparente = original.getColorModel().hasAlpha() && tieneTransparencia(escalar(original, 320));
        List<ImagenCodificada> salida = new ArrayList<>();
        salida.add(codificar("original", original, transparente));
        for (int lado : VERSIONES) {
            salida.add(codificar(Integer.toString(lado), escalar(original, lado), transparente));
        }
        return salida;
    }

    private static BufferedImage leer(byte[] bytes, long pixelesMaximos) throws ImagenInvalida {
        try (ImageInputStream entrada = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader lector = lector(entrada);
            try {
                int ancho = lector.getWidth(0);
                int alto = lector.getHeight(0);
                if ((long) ancho * alto > pixelesMaximos) {
                    throw new ImagenInvalida("La imagen tiene demasiados píxeles");
                }
                ImageReadParam parametros = lector.getDefaultReadParam();
                // Si es más del doble del máximo, se lee salteando píxeles: ocupa una fracción de la memoria.
                int salto = Math.max(1, Math.max(ancho, alto) / LADO_MAXIMO_ORIGINAL);
                if (salto > 1) {
                    parametros.setSourceSubsampling(salto, salto, 0, 0);
                }
                return estandarizar(lector.read(0, parametros));
            } finally {
                lector.dispose();
            }
        } catch (ImagenInvalida e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ImagenInvalida("No se pudo leer la imagen: puede estar dañada");
        }
    }

    private static ImageReader lector(ImageInputStream entrada) throws IOException {
        if (entrada == null) {
            throw new IOException("sin entrada");
        }
        Iterator<ImageReader> lectores = ImageIO.getImageReaders(entrada);
        if (!lectores.hasNext()) {
            throw new IOException("formato desconocido");
        }
        ImageReader lector = lectores.next();
        lector.setInput(entrada, true, true); // true, true: solo la primera imagen y sin leer metadatos
        return lector;
    }

    /** RGB (o RGB con transparencia) de 8 bits: así funcionan igual las fotos CMYK, en grises o con paleta. */
    private static BufferedImage estandarizar(BufferedImage imagen) {
        int tipo = imagen.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        if (imagen.getType() == tipo) {
            return imagen;
        }
        BufferedImage destino = new BufferedImage(imagen.getWidth(), imagen.getHeight(), tipo);
        Graphics2D g = destino.createGraphics();
        try {
            g.drawImage(imagen, 0, 0, null);
        } finally {
            g.dispose();
        }
        return destino;
    }

    /**
     * Gira o espeja la imagen según la orientación EXIF (1 a 8). Cada caso es una transformación exacta: no pierde
     * calidad.
     */
    static BufferedImage orientar(BufferedImage imagen, int orientacion) {
        if (orientacion <= OrientacionExif.NORMAL || orientacion > 8) {
            return imagen;
        }
        int w = imagen.getWidth();
        int h = imagen.getHeight();
        boolean giraDeCostado = orientacion >= 5;
        AffineTransform t = new AffineTransform();
        switch (orientacion) {
            case 2 -> { t.translate(w, 0); t.scale(-1, 1); }           // espejo horizontal
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }        // 180°
            case 4 -> { t.translate(0, h); t.scale(1, -1); }           // espejo vertical
            case 5 -> { t.rotate(Math.PI / 2); t.scale(1, -1); }       // transpuesta
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }    // 90° a la derecha (la más común)
            case 7 -> { t.translate(h, w); t.rotate(3 * Math.PI / 2); t.scale(1, -1); } // transversa
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); } // 90° a la izquierda
            default -> { }
        }
        BufferedImage destino = new BufferedImage(giraDeCostado ? h : w, giraDeCostado ? w : h, imagen.getType());
        Graphics2D g = destino.createGraphics();
        try {
            g.drawImage(imagen, t, null);
        } finally {
            g.dispose();
        }
        return destino;
    }

    /**
     * Achica la imagen para que su lado mayor sea {@code ladoMaximo} (nunca la agranda). Achica a la mitad varias veces
     * y después ajusta: achicar de golpe de 4000 a 320 px deja la foto "serruchada".
     */
    static BufferedImage escalar(BufferedImage imagen, int ladoMaximo) {
        int ancho = imagen.getWidth();
        int alto = imagen.getHeight();
        int lado = Math.max(ancho, alto);
        if (lado <= ladoMaximo) {
            return imagen;
        }
        double factor = (double) ladoMaximo / lado;
        int anchoFinal = Math.max(1, (int) Math.round(ancho * factor));
        int altoFinal = Math.max(1, (int) Math.round(alto * factor));
        BufferedImage actual = imagen;
        int w = ancho;
        int h = alto;
        do {
            w = Math.max(w / 2, anchoFinal);
            h = Math.max(h / 2, altoFinal);
            actual = dibujar(actual, w, h);
        } while (w != anchoFinal || h != altoFinal);
        return actual;
    }

    private static BufferedImage dibujar(BufferedImage origen, int ancho, int alto) {
        BufferedImage destino = new BufferedImage(ancho, alto, origen.getType());
        Graphics2D g = destino.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(origen, 0, 0, ancho, alto, null);
        } finally {
            g.dispose();
        }
        return destino;
    }

    private static boolean tieneTransparencia(BufferedImage imagen) {
        for (int y = 0; y < imagen.getHeight(); y++) {
            for (int x = 0; x < imagen.getWidth(); x++) {
                if ((imagen.getRGB(x, y) >>> 24) < 255) {
                    return true;
                }
            }
        }
        return false;
    }

    private static ImagenCodificada codificar(String nombre, BufferedImage imagen, boolean transparente) throws ImagenInvalida {
        try {
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            if (transparente) {
                ImageIO.write(imagen, "png", salida);
                return new ImagenCodificada(nombre, salida.toByteArray(), "image/png", "png", imagen.getWidth(), imagen.getHeight());
            }
            BufferedImage rgb = imagen.getType() == BufferedImage.TYPE_INT_RGB ? imagen : sinTransparencia(imagen);
            ImageWriter escritor = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (ImageOutputStream destino = ImageIO.createImageOutputStream(salida)) {
                escritor.setOutput(destino);
                ImageWriteParam parametros = escritor.getDefaultWriteParam();
                parametros.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                parametros.setCompressionQuality(CALIDAD_JPEG);
                escritor.write(null, new IIOImage(rgb, null, null), parametros); // null = sin metadatos: sin EXIF
            } finally {
                escritor.dispose();
            }
            return new ImagenCodificada(nombre, salida.toByteArray(), "image/jpeg", "jpg", rgb.getWidth(), rgb.getHeight());
        } catch (IOException e) {
            throw new ImagenInvalida("No se pudo procesar la imagen");
        }
    }

    /** Para JPEG: la transparencia (que es toda opaca) se descarta pintando sobre blanco. */
    private static BufferedImage sinTransparencia(BufferedImage imagen) {
        BufferedImage destino = new BufferedImage(imagen.getWidth(), imagen.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = destino.createGraphics();
        try {
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, imagen.getWidth(), imagen.getHeight());
            g.drawImage(imagen, 0, 0, null);
        } finally {
            g.dispose();
        }
        return destino;
    }
}
