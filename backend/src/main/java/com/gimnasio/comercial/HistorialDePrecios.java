package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * El historial de precios de UN plan y la regla para saber cuánto vale en una fecha (COM-02).
 *
 * <p>Es lógica pura, sin base ni Spring, para poder probarla con tests unitarios rápidos. La regla: el precio en
 * una fecha es el del tramo con la mayor {@code vigenteDesde} que no sea posterior a esa fecha.</p>
 *
 * <pre>
 *   desde 01/01 → $30.000      precioEn(15/02) = $30.000
 *   desde 01/03 → $33.000      precioEn(01/03) = $33.000   (el día de inicio ya rige el nuevo)
 *                              precioEn(31/12 del año anterior) = vacío (todavía no tenía precio)
 * </pre>
 */
public record HistorialDePrecios(List<Tramo> tramos) {

    /** Un precio y desde cuándo rige. */
    public record Tramo(long id, BigDecimal precio, LocalDate vigenteDesde) {
    }

    public HistorialDePrecios {
        // Copia ordenada: quien construye el historial no puede cambiarlo después ni depender del orden de la consulta.
        tramos = tramos.stream().sorted(Comparator.comparing(Tramo::vigenteDesde)).toList();
    }

    /** El tramo que rige en esa fecha, o vacío si el plan todavía no tenía precio. */
    public Optional<Tramo> vigenteEn(LocalDate fecha) {
        Tramo vigente = null;
        for (Tramo tramo : tramos) {
            if (tramo.vigenteDesde().isAfter(fecha)) {
                break; // están ordenados: los que siguen son todavía más futuros
            }
            vigente = tramo;
        }
        return Optional.ofNullable(vigente);
    }

    /** El precio que rige en esa fecha. */
    public Optional<BigDecimal> precioEn(LocalDate fecha) {
        return vigenteEn(fecha).map(Tramo::precio);
    }

    /** El próximo cambio de precio después de esa fecha (un aumento programado), si hay. */
    public Optional<Tramo> proximoDespuesDe(LocalDate fecha) {
        return tramos.stream().filter(t -> t.vigenteDesde().isAfter(fecha)).findFirst();
    }

    /** ¿Ese tramo ya empezó a regir? Un tramo que ya rige es historia: no se puede cancelar. */
    public static boolean yaRige(Tramo tramo, LocalDate hoy) {
        return !tramo.vigenteDesde().isAfter(hoy);
    }
}
