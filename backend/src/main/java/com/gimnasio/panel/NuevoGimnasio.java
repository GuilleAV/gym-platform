package com.gimnasio.panel;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Lo que completa el superadmin en "Nuevo gimnasio".
 *
 * @param slug                identificador corto y único, en minúsculas con guiones (ej. {@code gym-norte})
 * @param nombre              nombre para mostrar (ej. {@code Gym Norte})
 * @param dominio             dominio por el que se va a entrar (ej. {@code gym-norte.localhost})
 * @param emailAdministrador  correo del primer administrador: le llega la invitación
 * @param nombreAdministrador nombre del primer administrador
 */
public record NuevoGimnasio(String slug, String nombre, String dominio, String emailAdministrador,
        String nombreAdministrador) {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** Los errores de formato, como "campo: motivo" (el mismo formato que el resto de la API). Vacío = todo bien. */
    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        if (slug == null || slug.length() > 50 || !SLUG.matcher(slug).matches()) {
            errores.add("slug: solo minúsculas, números y guiones, hasta 50 caracteres (ej. gym-norte)");
        }
        if (vacio(nombre) || nombre.strip().length() > 150) {
            errores.add("nombre: obligatorio, hasta 150 caracteres");
        }
        if (vacio(dominio) || dominio.strip().length() > 253) {
            errores.add("dominio: obligatorio (ej. gym-norte.localhost)");
        }
        if (vacio(emailAdministrador) || emailAdministrador.strip().length() > 254
                || !EMAIL.matcher(emailAdministrador.strip()).matches()) {
            errores.add("emailAdministrador: un correo válido");
        }
        if (vacio(nombreAdministrador) || nombreAdministrador.strip().length() > 150) {
            errores.add("nombreAdministrador: obligatorio, hasta 150 caracteres");
        }
        return errores;
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }
}
