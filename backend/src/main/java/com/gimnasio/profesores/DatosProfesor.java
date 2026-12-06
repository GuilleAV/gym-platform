package com.gimnasio.profesores;

import java.util.ArrayList;
import java.util.List;

/** Lo profesional de un profesor: lo que se edita en su ficha y lo que deja en la postulación. */
public record DatosProfesor(String celular, String formacion, String especialidades, String presentacion) {

    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        if (celular != null && !celular.isBlank() && !celular.strip().matches("\\+?[0-9 ()-]{6,20}")) {
            errores.add("celular: solo números, espacios, +, guiones o paréntesis (6 a 20)");
        }
        largo(errores, "formacion", formacion, 1000);
        largo(errores, "especialidades", especialidades, 300);
        largo(errores, "presentacion", presentacion, 1000);
        return errores;
    }

    /** Sin espacios de más y con los vacíos como null. */
    public DatosProfesor limpios() {
        return new DatosProfesor(limpio(celular), limpio(formacion), limpio(especialidades), limpio(presentacion));
    }

    private static void largo(List<String> errores, String campo, String valor, int maximo) {
        if (valor != null && valor.strip().length() > maximo) {
            errores.add(campo + ": hasta " + maximo + " caracteres");
        }
    }

    private static String limpio(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }
}
