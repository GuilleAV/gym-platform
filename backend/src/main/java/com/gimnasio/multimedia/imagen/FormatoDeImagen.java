package com.gimnasio.multimedia.imagen;

import java.util.Optional;

/**
 * Qué es un archivo, mirando sus primeros bytes ("números mágicos") y no su nombre ni lo que dice el navegador.
 *
 * <p>Un archivo llamado {@code foto.jpg} puede ser cualquier cosa (un programa, un HTML con un script). Los primeros
 * bytes no mienten: un JPEG siempre empieza con {@code FF D8 FF}, un PNG con {@code 89 50 4E 47 0D 0A 1A 0A} y un WebP
 * con {@code RIFF????WEBP}.</p>
 */
public enum FormatoDeImagen {
    JPEG, PNG, WEBP;

    public static Optional<FormatoDeImagen> detectar(byte[] bytes) {
        if (bytes == null) {
            return Optional.empty();
        }
        if (empiezaCon(bytes, 0, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(JPEG);
        }
        if (empiezaCon(bytes, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return Optional.of(PNG);
        }
        if (empiezaCon(bytes, 0, 'R', 'I', 'F', 'F') && empiezaCon(bytes, 8, 'W', 'E', 'B', 'P')) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    private static boolean empiezaCon(byte[] bytes, int desde, int... esperados) {
        if (bytes.length < desde + esperados.length) {
            return false;
        }
        for (int i = 0; i < esperados.length; i++) {
            if ((bytes[desde + i] & 0xFF) != esperados[i]) {
                return false;
            }
        }
        return true;
    }
}
