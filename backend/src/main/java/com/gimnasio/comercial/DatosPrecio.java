package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Un precio nuevo para un plan: un aumento (o una baja) que empieza a regir en una fecha (UC-11).
 *
 * @param vigenteDesde obligatorio: un aumento siempre dice desde cuándo
 */
public record DatosPrecio(BigDecimal precio, LocalDate vigenteDesde) {

    /** El máximo que entra en DECIMAL(12,2): 10 dígitos enteros. */
    static final BigDecimal MAXIMO = new BigDecimal("9999999999.99");

    public List<String> errores() {
        List<String> errores = new ArrayList<>();
        validarPrecio(errores, precio);
        if (vigenteDesde == null) {
            errores.add("vigenteDesde: obligatorio");
        }
        return errores;
    }

    /**
     * Positivo, con hasta 2 decimales y que entre en la columna. Se valida acá y no se deja que la base lo redondee:
     * MySQL guardaría 100.005 como 100.01 sin avisar, y con plata eso no se acepta.
     */
    static void validarPrecio(List<String> errores, BigDecimal precio) {
        if (precio == null) {
            errores.add("precio: obligatorio");
        } else if (precio.signum() <= 0) {
            errores.add("precio: mayor que cero");
        } else if (precio.stripTrailingZeros().scale() > 2) {
            errores.add("precio: hasta 2 decimales");
        } else if (precio.compareTo(MAXIMO) > 0) {
            errores.add("precio: demasiado grande");
        }
    }
}
