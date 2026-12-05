package com.gimnasio.entrenamiento;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Enlaces de video permitidos (ADR-0012 §5, RUT-04: "enlaces externos seleccionados"): solo https, solo YouTube o
 * Vimeo, y solo si apuntan a <b>un video</b> (no a un canal o una búsqueda). Así la pantalla siempre puede
 * incrustarlo, y el profesor se entera al guardar si pegó un enlace que no sirve.
 *
 * <p>La app lo incrusta con {@code youtube-nocookie.com} / {@code player.vimeo.com?dnt=1}: no dejan cookies de
 * seguimiento. La misma regla está en el front ({@code enlace-de-video.ts}); los dos tienen tests con los mismos casos.
 */
public final class EnlaceDeVideo {

    private static final Set<String> HOSTS_YOUTUBE = Set.of("youtube.com", "www.youtube.com", "m.youtube.com");
    private static final Set<String> HOSTS_VIMEO = Set.of("vimeo.com", "www.vimeo.com");
    private static final Pattern ID_YOUTUBE = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern RUTA_YOUTUBE = Pattern.compile("^/(?:shorts|embed|live)/([A-Za-z0-9_-]{11})/?$");
    private static final Pattern RUTA_VIMEO = Pattern.compile("^/(\\d{1,12})/?$");
    private static final Pattern RUTA_PLAYER_VIMEO = Pattern.compile("^/video/(\\d{1,12})/?$");
    private static final int LARGO_MAXIMO = 300;

    private EnlaceDeVideo() {
    }

    /** El enlace limpio si es válido; vacío si no lo es. Null o en blanco = "sin video" (válido). */
    public static Optional<String> validar(String enlace) {
        if (enlace == null || enlace.isBlank()) {
            return Optional.of("");
        }
        String limpio = enlace.strip();
        return limpio.length() <= LARGO_MAXIMO && incrustable(limpio).isPresent() ? Optional.of(limpio) : Optional.empty();
    }

    /** La dirección para incrustarlo sin cookies de seguimiento, si el enlace es un video de YouTube o Vimeo. */
    public static Optional<String> incrustable(String enlace) {
        URI uri;
        try {
            uri = new URI(enlace.strip());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || uri.getHost() == null || uri.getPort() != -1) {
            return Optional.empty();
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String ruta = uri.getPath() == null ? "" : uri.getPath();
        if ("youtu.be".equals(host)) {
            return coincide(Pattern.compile("^/([A-Za-z0-9_-]{11})/?$"), ruta).map(EnlaceDeVideo::youtube);
        }
        if (HOSTS_YOUTUBE.contains(host)) {
            if ("/watch".equals(ruta)) {
                return parametro(uri.getRawQuery(), "v").filter(id -> ID_YOUTUBE.matcher(id).matches()).map(EnlaceDeVideo::youtube);
            }
            return coincide(RUTA_YOUTUBE, ruta).map(EnlaceDeVideo::youtube);
        }
        if (HOSTS_VIMEO.contains(host)) {
            return coincide(RUTA_VIMEO, ruta).map(EnlaceDeVideo::vimeo);
        }
        if ("player.vimeo.com".equals(host)) {
            return coincide(RUTA_PLAYER_VIMEO, ruta).map(EnlaceDeVideo::vimeo);
        }
        return Optional.empty();
    }

    private static String youtube(String id) {
        return "https://www.youtube-nocookie.com/embed/" + id;
    }

    private static String vimeo(String id) {
        return "https://player.vimeo.com/video/" + id + "?dnt=1";
    }

    private static Optional<String> coincide(Pattern patron, String ruta) {
        Matcher m = patron.matcher(ruta);
        return m.matches() ? Optional.of(m.group(1)) : Optional.empty();
    }

    private static Optional<String> parametro(String consulta, String nombre) {
        if (consulta == null) {
            return Optional.empty();
        }
        for (String par : consulta.split("&")) {
            int igual = par.indexOf('=');
            if (igual > 0 && par.substring(0, igual).equals(nombre)) {
                return Optional.of(par.substring(igual + 1));
            }
        }
        return Optional.empty();
    }
}
