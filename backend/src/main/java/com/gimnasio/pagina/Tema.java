package com.gimnasio.pagina;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * El tema de la página: logo y colores (ADR-0009 §3). Solo lo cambia el superadmin.
 *
 * @param logo            id de una foto de la galería (pública y lista), o null
 * @param colorPrincipal  {@code #RRGGBB}
 * @param colorSecundario {@code #RRGGBB}
 * @param modo            {@code CLARO} u {@code OSCURO} (ADR-0017). Si no viene, CLARO: un editor viejo nunca deja
 *                        un valor inventado.
 */
@JsonIgnoreProperties(ignoreUnknown = true) // un campo de más se descarta: nunca llega a la base
public record Tema(String logo, String colorPrincipal, String colorSecundario, String modo) {

    public static final Tema POR_DEFECTO = new Tema(null, "#1D4ED8", "#F59E0B");
    private static final Pattern COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    /** Presets cerrados: agregar uno nuevo = un valor más acá, en la migración y en el frontend. */
    public static final List<String> MODOS = List.of("CLARO", "OSCURO");

    @JsonCreator // con dos constructores, que el JSON use siempre el completo (el que normaliza el modo)
    public Tema {
        logo = logo == null || logo.isBlank() ? null : logo.strip();
        colorPrincipal = colorPrincipal == null ? null : colorPrincipal.strip().toUpperCase(java.util.Locale.ROOT);
        colorSecundario = colorSecundario == null ? null : colorSecundario.strip().toUpperCase(java.util.Locale.ROOT);
        modo = modo == null || modo.isBlank() ? "CLARO" : modo.strip().toUpperCase(java.util.Locale.ROOT);
    }

    /** Un tema claro (el de siempre). */
    public Tema(String logo, String colorPrincipal, String colorSecundario) {
        this(logo, colorPrincipal, colorSecundario, "CLARO");
    }

    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        if (colorPrincipal == null || !COLOR.matcher(colorPrincipal).matches()) {
            errores.add("colorPrincipal: un color como #1D4ED8");
        }
        if (colorSecundario == null || !COLOR.matcher(colorSecundario).matches()) {
            errores.add("colorSecundario: un color como #F59E0B");
        }
        if (!MODOS.contains(modo)) {
            errores.add("modo: CLARO u OSCURO");
        }
        Validador v = new Validador("tema");
        v.foto("logo", logo, false);
        errores.addAll(v.errores().stream().map(e -> e.replaceFirst("^tema\\.", "")).toList());
        return errores;
    }
}
