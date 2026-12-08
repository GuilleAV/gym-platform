package com.gimnasio.comercial;

import java.time.LocalDate;

/**
 * Las fechas de una membresía y las reglas sobre ellas (ADR-0018 paso 2). Lógica pura, para tests unitarios.
 *
 * <p>Una membresía rige desde {@code desde} hasta el primero de estos que exista: {@code vence} (fin natural de un
 * paquete) o {@code hasta} (fin anticipado: baja, cambio de plan). Si no hay ninguno, está abierta.</p>
 */
public record Periodo(LocalDate desde, LocalDate vence, LocalDate hasta) {

    /** Cómo está una membresía en una fecha. */
    public enum Estado {
        /** Todavía no empezó. */
        PROGRAMADA,
        /** Rige hoy. */
        VIGENTE,
        /** Paquete que llegó a su vencimiento. */
        VENCIDA,
        /** Terminó antes: baja, cambio de plan o cancelación. */
        TERMINADA
    }

    /** El último día en que rige, o null si está abierta. */
    public LocalDate ultimoDia() {
        if (vence == null) {
            return hasta;
        }
        return hasta == null || vence.isBefore(hasta) ? vence : hasta;
    }

    public Estado estadoEn(LocalDate fecha) {
        if (desde.isAfter(fecha)) {
            return Estado.PROGRAMADA;
        }
        LocalDate ultimo = ultimoDia();
        if (ultimo == null || !ultimo.isBefore(fecha)) {
            return Estado.VIGENTE;
        }
        // Terminó: ¿por su vencimiento natural o antes de tiempo?
        return hasta != null && (vence == null || hasta.isBefore(vence)) ? Estado.TERMINADA : Estado.VENCIDA;
    }

    /** ¿Rige ese día? */
    public boolean rigeEn(LocalDate fecha) {
        return estadoEn(fecha) == Estado.VIGENTE;
    }

    /** ¿Comparten al menos un día? Dos períodos abiertos siempre se superponen. */
    public boolean seSuperponeCon(Periodo otro) {
        LocalDate miFin = ultimoDia();
        LocalDate suFin = otro.ultimoDia();
        boolean empiezoAntesDeQueTermine = suFin == null || !desde.isAfter(suFin);
        boolean empiezaAntesDeQueTermine = miFin == null || !otro.desde.isAfter(miFin);
        return empiezoAntesDeQueTermine && empiezaAntesDeQueTermine;
    }

    /** El primer día del mes de esa fecha: el límite para cargar fechas hacia atrás. */
    public static LocalDate primeroDelMes(LocalDate fecha) {
        return fecha.withDayOfMonth(1);
    }
}
