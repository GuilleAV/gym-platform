package com.gimnasio.multimedia.imagen;

/**
 * Lee la orientación EXIF de un JPEG (la etiqueta 0x0112): cómo estaba el celular cuando se sacó la foto.
 *
 * <p><b>Por qué importa:</b> los celulares guardan la foto "acostada" y anotan en el EXIF "girala 90°". Como al
 * procesar se borran los datos EXIF (pueden traer la ubicación GPS), primero hay que girar la imagen de verdad; si no,
 * las fotos verticales quedarían de costado.</p>
 *
 * <p>Es un lector mínimo y defensivo: la foto viene de afuera y puede estar rota o armada a propósito para romper al
 * que la lee. Ante cualquier cosa rara, devuelve 1 ("sin girar"), nunca falla ni lee fuera del arreglo.</p>
 */
public final class OrientacionExif {

    public static final int NORMAL = 1;
    private static final int TAG_ORIENTACION = 0x0112;

    private OrientacionExif() {
    }

    /** La orientación (1 a 8) del JPEG, o {@link #NORMAL} si no tiene, no es un JPEG o está mal formada. */
    public static int de(byte[] jpeg) {
        try {
            return leer(jpeg);
        } catch (RuntimeException e) {
            return NORMAL; // defensa extra: cualquier índice inesperado cuenta como "sin datos"
        }
    }

    private static int leer(byte[] b) {
        if (b == null || b.length < 4 || (b[0] & 0xFF) != 0xFF || (b[1] & 0xFF) != 0xD8) {
            return NORMAL;
        }
        int i = 2;
        while (i + 4 <= b.length) {
            if ((b[i] & 0xFF) != 0xFF) {
                return NORMAL;
            }
            int marcador = b[i + 1] & 0xFF;
            if (marcador == 0xDA || marcador == 0xD9) { // empiezan los datos de la imagen: ya no hay EXIF
                return NORMAL;
            }
            int largo = ((b[i + 2] & 0xFF) << 8) | (b[i + 3] & 0xFF);
            if (largo < 2 || i + 2 + largo > b.length) {
                return NORMAL;
            }
            int datos = i + 4;
            if (marcador == 0xE1 && largo >= 8 && esExif(b, datos)) {
                return orientacionTiff(b, datos + 6, i + 2 + largo);
            }
            i += 2 + largo;
        }
        return NORMAL;
    }

    private static boolean esExif(byte[] b, int i) {
        return b[i] == 'E' && b[i + 1] == 'x' && b[i + 2] == 'i' && b[i + 3] == 'f' && b[i + 4] == 0 && b[i + 5] == 0;
    }

    /** {@code inicio} = comienzo del encabezado TIFF; {@code fin} = fin del segmento (nunca se lee más allá). */
    private static int orientacionTiff(byte[] b, int inicio, int fin) {
        if (inicio + 8 > fin) {
            return NORMAL;
        }
        boolean intel;
        if (b[inicio] == 'I' && b[inicio + 1] == 'I') {
            intel = true;
        } else if (b[inicio] == 'M' && b[inicio + 1] == 'M') {
            intel = false;
        } else {
            return NORMAL;
        }
        if (u16(b, inicio + 2, intel) != 42) {
            return NORMAL;
        }
        long desplazamiento = u32(b, inicio + 4, intel);
        if (desplazamiento < 8 || inicio + desplazamiento + 2 > fin) {
            return NORMAL;
        }
        int ifd = (int) (inicio + desplazamiento);
        int entradas = u16(b, ifd, intel);
        for (int e = 0; e < entradas; e++) {
            int entrada = ifd + 2 + e * 12;
            if (entrada + 12 > fin) {
                return NORMAL;
            }
            if (u16(b, entrada, intel) == TAG_ORIENTACION) {
                int valor = u16(b, entrada + 8, intel); // tipo SHORT: el valor va en los primeros 2 bytes
                return valor >= 1 && valor <= 8 ? valor : NORMAL;
            }
        }
        return NORMAL;
    }

    private static int u16(byte[] b, int i, boolean intel) {
        return intel ? (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8) : ((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF);
    }

    private static long u32(byte[] b, int i, boolean intel) {
        return intel
                ? (b[i] & 0xFFL) | ((b[i + 1] & 0xFFL) << 8) | ((b[i + 2] & 0xFFL) << 16) | ((b[i + 3] & 0xFFL) << 24)
                : ((b[i] & 0xFFL) << 24) | ((b[i + 1] & 0xFFL) << 16) | ((b[i + 2] & 0xFFL) << 8) | (b[i + 3] & 0xFFL);
    }
}
