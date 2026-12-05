package com.gimnasio.pagina;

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
 */
@JsonIgnoreProperties(ignoreUnknown = true) // un campo de más se descarta: nunca llega a la base
public record Tema(String logo, String colorPrincipal, String colorSecundario) {

    public static final Tema POR_DEFECTO = new Tema(null, "#1D4ED8", "#F59E0B");
    private static final Pattern COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    public Tema {
        logo = logo == null || logo.isBlank() ? null : logo.strip();
        colorPrincipal = colorPrincipal == null ? null : colorPrincipal.strip().toUpperCase(java.util.Locale.ROOT);
        colorSecundario = colorSecundario == null ? null : colorSecundario.strip().toUpperCase(java.util.Locale.ROOT);
    }

    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        if (colorPrincipal == null || !COLOR.matcher(colorPrincipal).matches()) {
            errores.add("colorPrincipal: un color como #1D4ED8");
        }
        if (colorSecundario == null || !COLOR.matcher(colorSecundario).matches()) {
            errores.add("colorSecundario: un color como #F59E0B");
        }
        Validador v = new Validador("tema");
        v.foto("logo", logo, false);
        errores.addAll(v.errores().stream().map(e -> e.replaceFirst("^tema\\.", "")).toList());
        return errores;
    }
}
