package com.gimnasio.entrenamiento;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Enlaces de video permitidos (ADR-0012, RUT-04: "enlaces externos seleccionados"): solo https y solo YouTube o
 * Vimeo. Así la pantalla puede mostrarlos incrustados sin abrir la puerta a cualquier página.
 */
public final class EnlaceDeVideo {

    private static final Set<String> HOSTS = Set.of("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be",
            "vimeo.com", "www.vimeo.com", "player.vimeo.com");
    private static final int LARGO_MAXIMO = 300;

    private EnlaceDeVideo() {
    }

    /** El enlace limpio si es válido; vacío si no lo es. Null o en blanco = "sin video" (válido). */
    public static Optional<String> validar(String enlace) {
        if (enlace == null || enlace.isBlank()) {
            return Optional.of("");
        }
        String limpio = enlace.strip();
        if (limpio.length() > LARGO_MAXIMO) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(limpio);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(uri.getScheme()) && HOSTS.contains(host) && uri.getUserInfo() == null
                    ? Optional.of(limpio) : Optional.empty();
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }
}
