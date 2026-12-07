package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lo que se carga al crear un plan, con su primer precio (UC-10).
 *
 * <p>El tipo, las clases y la vigencia no se pueden cambiar después de crearlo: si el gimnasio cambia las condiciones
 * de un paquete, crea un plan nuevo y desactiva el viejo. Así nadie cambia "en silencio" lo que se le vendió a un
 * alumno (RN-06).</p>
 *
 * @param vigenteDesde desde cuándo rige el primer precio; si viene vacío, desde hoy
 */
public record DatosPlan(String nombre, String descripcion, String tipo, Integer clases, Integer vigenciaDias,
        BigDecimal precio, LocalDate vigenteDesde) {

    public static final String MENSUAL = "MENSUAL";
    public static final String PAQUETE = "PAQUETE";

    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        validarTextos(errores, nombre, descripcion);
        String t = tipoNormalizado();
        if (t == null) {
            errores.add("tipo: MENSUAL o PAQUETE");
        } else if (MENSUAL.equals(t)) {
            if (clases != null || vigenciaDias != null) {
                errores.add("clases y vigenciaDias: solo para planes de tipo PAQUETE");
            }
        } else {
            if (clases == null || clases < 1 || clases > 999) {
                errores.add("clases: de 1 a 999");
            }
            if (vigenciaDias == null || vigenciaDias < 1 || vigenciaDias > 3660) {
                errores.add("vigenciaDias: de 1 a 3660");
            }
        }
        DatosPrecio.validarPrecio(errores, precio);
        return errores;
    }

    /** MENSUAL / PAQUETE en mayúsculas, o null si no es ninguno de los dos. */
    public String tipoNormalizado() {
        if (tipo == null) {
            return null;
        }
        String t = tipo.strip().toUpperCase(Locale.ROOT);
        return MENSUAL.equals(t) || PAQUETE.equals(t) ? t : null;
    }

    /** Nombre y descripción: lo único editable de un plan ya creado. */
    public record Textos(String nombre, String descripcion) {

        public List<String> errores() {
            List<String> errores = new ArrayList<>();
            validarTextos(errores, nombre, descripcion);
            return errores;
        }
    }

    static void validarTextos(List<String> errores, String nombre, String descripcion) {
        if (nombre == null || nombre.isBlank()) {
            errores.add("nombre: obligatorio");
        } else if (nombre.strip().length() > 80) {
            errores.add("nombre: hasta 80 caracteres");
        }
        if (descripcion != null && descripcion.strip().length() > 500) {
            errores.add("descripcion: hasta 500 caracteres");
        }
    }

    static String limpio(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }
}
