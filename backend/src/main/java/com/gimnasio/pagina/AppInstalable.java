package com.gimnasio.pagina;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.gimnasio.multimedia.ServicioMedia;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * La app instalable (PWA) de cada gimnasio (RUT-05, ADR-0015): el manifiesto y los íconos salen de los datos del
 * gimnasio del dominio, así cada uno se instala con SU nombre, color y logo, sin compilar nada por gimnasio.
 *
 * <p>Los íconos se dibujan con Java2D (sin fuentes: no dependen de lo instalado en el servidor):</p>
 * <ul>
 *   <li>con logo: el logo sobre un círculo blanco, en el color principal;</li>
 *   <li>sin logo: una mancuerna blanca sobre el color principal.</li>
 * </ul>
 * <p>Todo queda dentro del 60 % central, la "zona segura" de los íconos <i>maskable</i> (Android los recorta en
 * círculo, gota o cuadrado según el teléfono).</p>
 */
@Service
public class AppInstalable {

    private static final Logger log = LoggerFactory.getLogger(AppInstalable.class);
    public static final List<Integer> LADOS = List.of(180, 192, 512);
    private static final int MAXIMO_EN_MEMORIA = 300;

    /** Íconos ya dibujados. La clave incluye el logo y el color: si cambia el tema, la clave es otra. */
    private final Map<String, byte[]> iconos = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> mayor) {
            return size() > MAXIMO_EN_MEMORIA;
        }
    });

    private final ServicioPagina pagina;
    private final ServicioMedia media;

    AppInstalable(ServicioPagina pagina, ServicioMedia media) {
        this.pagina = pagina;
        this.media = media;
    }

    /** El manifiesto web (https://www.w3.org/TR/appmanifest/) del gimnasio actual. */
    public Map<String, Object> manifiesto() {
        ServicioPagina.PaginaPublica p = pagina.publicada();
        Tema tema = p.tema() == null ? Tema.POR_DEFECTO : p.tema();
        String version = version(tema);
        List<Map<String, String>> iconosDelManifiesto = new ArrayList<>();
        for (int lado : List.of(192, 512)) {
            iconosDelManifiesto.add(Map.of("src", "/api/app/icono-" + lado + ".png?v=" + version, "sizes", lado + "x" + lado,
                    "type", "image/png", "purpose", "any"));
        }
        iconosDelManifiesto.add(Map.of("src", "/api/app/icono-512.png?v=" + version, "sizes", "512x512", "type", "image/png",
                "purpose", "maskable"));
        Map<String, Object> manifiesto = new LinkedHashMap<>();
        manifiesto.put("id", "/");
        manifiesto.put("name", p.gimnasio());
        manifiesto.put("short_name", nombreCorto(p.gimnasio()));
        manifiesto.put("description", "La app de " + p.gimnasio() + ": tu rutina, tus series y tu progreso.");
        manifiesto.put("lang", "es");
        manifiesto.put("start_url", "/ingresar");
        manifiesto.put("scope", "/");
        manifiesto.put("display", "standalone");
        // La pantalla de arranque de la app instalada, del color de fondo del tema (negro en modo oscuro).
        manifiesto.put("background_color", "OSCURO".equals(tema.modo()) ? "#0A0A0A" : "#FFFFFF");
        manifiesto.put("theme_color", tema.colorPrincipal());
        manifiesto.put("icons", iconosDelManifiesto);
        return manifiesto;
    }

    /** El ícono PNG de {@code lado} píxeles. Vacío si el tamaño no es uno de {@link #LADOS}. */
    public Optional<byte[]> icono(int lado) {
        if (!LADOS.contains(lado)) {
            return Optional.empty();
        }
        Tema tema = Optional.ofNullable(pagina.publicada().tema()).orElse(Tema.POR_DEFECTO);
        String clave = ContextoGimnasio.actual().id() + "|" + lado + "|" + version(tema);
        byte[] guardado = iconos.get(clave);
        if (guardado != null) {
            return Optional.of(guardado);
        }
        byte[] nuevo = dibujar(lado, tema);
        iconos.put(clave, nuevo);
        return Optional.of(nuevo);
    }

    /** Cambia cuando cambia el logo o el color: los navegadores piden el ícono nuevo. */
    static String version(Tema tema) {
        return Integer.toHexString((tema.logo() + "|" + tema.colorPrincipal()).hashCode());
    }

    /** Hasta 12 caracteres (lo que entra debajo del ícono en el celular), cortando por palabras si se puede. */
    static String nombreCorto(String nombre) {
        if (nombre.length() <= 12) {
            return nombre;
        }
        StringBuilder corto = new StringBuilder();
        for (String palabra : nombre.split("\\s+")) {
            if (corto.length() + palabra.length() + (corto.isEmpty() ? 0 : 1) > 12) {
                break;
            }
            corto.append(corto.isEmpty() ? "" : " ").append(palabra);
        }
        return corto.isEmpty() ? nombre.substring(0, 12) : corto.toString();
    }

    byte[] dibujar(int lado, Tema tema) {
        BufferedImage imagen = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = imagen.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.decode(tema.colorPrincipal()));
            g.fillRect(0, 0, lado, lado);
            Optional<BufferedImage> logo = leerLogo(tema.logo());
            if (logo.isPresent()) {
                dibujarLogo(g, lado, logo.get());
            } else {
                dibujarMancuerna(g, lado);
            }
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            ImageIO.write(imagen, "png", salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Optional<BufferedImage> leerLogo(String logo) {
        if (logo == null) {
            return Optional.empty();
        }
        try {
            var archivo = media.archivo(logo, "800").filter(ServicioMedia.Archivo::publica);
            if (archivo.isEmpty()) {
                return Optional.empty();
            }
            try (InputStream entrada = media.abrir(archivo.get())) {
                return Optional.ofNullable(ImageIO.read(entrada));
            }
        } catch (IOException e) {
            // Sin logo se dibuja el ícono genérico: la app se instala igual.
            log.warn("No se pudo leer el logo para el ícono de la app: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** El logo, achicado sin deformar, sobre un círculo blanco: se ve bien sea oscuro o claro. */
    private static void dibujarLogo(Graphics2D g, int lado, BufferedImage logo) {
        int circulo = Math.round(lado * 0.72f);
        int inicioCirculo = (lado - circulo) / 2;
        g.setColor(Color.WHITE);
        g.fillOval(inicioCirculo, inicioCirculo, circulo, circulo);
        double caja = lado * 0.48;
        double escala = Math.min(caja / logo.getWidth(), caja / logo.getHeight());
        int ancho = (int) Math.round(logo.getWidth() * escala);
        int alto = (int) Math.round(logo.getHeight() * escala);
        g.drawImage(logo, (lado - ancho) / 2, (lado - alto) / 2, ancho, alto, null);
    }

    /** Una mancuerna blanca centrada: barra y dos pares de discos. */
    private static void dibujarMancuerna(Graphics2D g, int lado) {
        g.setColor(Color.WHITE);
        float u = lado / 100f;
        int centro = lado / 2;
        int largoBarra = Math.round(52 * u);
        int grosorBarra = Math.round(6 * u);
        g.fillRoundRect(centro - largoBarra / 2, centro - grosorBarra / 2, largoBarra, grosorBarra, grosorBarra, grosorBarra);
        int[][] discos = {{-26, 7, 30}, {-18, 6, 22}, {12, 6, 22}, {19, 7, 30}};
        for (int[] d : discos) {
            int x = centro + Math.round(d[0] * u);
            int ancho = Math.round(d[1] * u);
            int alto = Math.round(d[2] * u);
            int radio = Math.round(2 * u);
            g.fillRoundRect(x, centro - alto / 2, ancho, alto, radio, radio);
        }
    }
}
