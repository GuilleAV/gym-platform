package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Las reglas de plata de las cuotas (ADR-0018 §5 y §6), como lógica pura: sin base ni Spring, para probarlas con
 * tests unitarios rápidos. Todo con {@link BigDecimal} y redondeo HALF_UP a 2 decimales.
 */
public final class ReglasDeCobro {

    public enum TipoValor { PORCENTAJE, MONTO }

    /** "Desde el día {@code dia} del mes de la cuota, se cobra {@code valor} (porcentaje del saldo o monto fijo)". */
    public record Tramo(int dia, TipoValor tipo, BigDecimal valor) {
    }

    private ReglasDeCobro() {
    }

    /** "11:PORCENTAJE:10;20:PORCENTAJE:20" → tramos ordenados por día. Lanza IllegalArgumentException si está mal. */
    public static List<Tramo> leerTramos(String texto) {
        List<Tramo> tramos = new ArrayList<>();
        if (texto == null || texto.isBlank()) {
            return tramos;
        }
        for (String parte : texto.split(";")) {
            String[] campos = parte.strip().split(":");
            if (campos.length != 3) {
                throw new IllegalArgumentException("tramo mal escrito: " + parte);
            }
            int dia = Integer.parseInt(campos[0].strip());
            TipoValor tipo = TipoValor.valueOf(campos[1].strip().toUpperCase(Locale.ROOT));
            BigDecimal valor = new BigDecimal(campos[2].strip());
            tramos.add(new Tramo(dia, tipo, valor));
        }
        tramos.sort(Comparator.comparingInt(Tramo::dia));
        return tramos;
    }

    /** Lo inverso de {@link #leerTramos}. */
    public static String escribirTramos(List<Tramo> tramos) {
        return String.join(";", tramos.stream().sorted(Comparator.comparingInt(Tramo::dia))
                .map(t -> t.dia() + ":" + t.tipo() + ":" + t.valor().stripTrailingZeros().toPlainString()).toList());
    }

    /** Errores de una lista de tramos (para la pantalla de configuración). Vacía si está bien. */
    public static List<String> erroresDeTramos(List<Tramo> tramos) {
        List<String> errores = new ArrayList<>();
        if (tramos.size() > 5) {
            errores.add("recargoTramos: como mucho 5 tramos");
        }
        java.util.Set<Integer> dias = new java.util.HashSet<>();
        for (Tramo t : tramos) {
            if (t.dia() < 1 || t.dia() > 31) {
                errores.add("recargoTramos: el día va de 1 a 31");
            }
            if (!dias.add(t.dia())) {
                errores.add("recargoTramos: hay dos tramos el mismo día");
            }
            if (t.valor() == null || t.valor().signum() <= 0) {
                errores.add("recargoTramos: el valor tiene que ser mayor que cero");
            } else if (t.tipo() == TipoValor.PORCENTAJE && t.valor().compareTo(new BigDecimal("100")) > 0) {
                errores.add("recargoTramos: un porcentaje va hasta 100");
            } else if (t.valor().stripTrailingZeros().scale() > 2) {
                errores.add("recargoTramos: hasta 2 decimales");
            }
        }
        return errores;
    }

    /**
     * El recargo por pagar fuera de término (ADR-0018 §5.3). Se cobra solo si se cumplen LAS DOS condiciones: la fecha
     * de pago es posterior al vencimiento y el alumno vino al gimnasio entre el vencimiento y el pago. El tramo que
     * se aplica es el último cuyo día (en el mes de la cuota) ya llegó; si se paga en un mes posterior, el último.
     *
     * @param saldo lo que falta pagar de la cuota antes del recargo
     */
    public static BigDecimal recargo(BigDecimal saldo, String periodo, LocalDate vence, LocalDate fechaPago,
            boolean vinoDespuesDelVencimiento, List<Tramo> tramos) {
        if (saldo.signum() <= 0 || !fechaPago.isAfter(vence) || !vinoDespuesDelVencimiento || tramos.isEmpty()) {
            return BigDecimal.ZERO.setScale(2);
        }
        YearMonth mes = YearMonth.parse(periodo);
        Tramo aplicable = null;
        for (Tramo t : tramos) {
            LocalDate desde = mes.atDay(Math.min(t.dia(), mes.lengthOfMonth()));
            if (!fechaPago.isBefore(desde)) {
                aplicable = t;
            }
        }
        if (aplicable == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return aplicable.tipo() == TipoValor.PORCENTAJE ? porcentaje(saldo, aplicable.valor()) : redondear(aplicable.valor());
    }

    /**
     * Cuánto descuenta una bonificación sobre una cuota, sin dejarla negativa.
     *
     * @param base  el monto base de la cuota (sobre él se calcula el porcentaje)
     * @param saldo lo que falta pagar: la bonificación nunca descuenta más que eso
     */
    public static BigDecimal bonificacion(BigDecimal base, BigDecimal saldo, TipoValor tipo, BigDecimal valor) {
        if (saldo.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal descuento = tipo == TipoValor.PORCENTAJE ? porcentaje(base, valor) : redondear(valor);
        return descuento.min(saldo).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Ingreso tardío (ADR-0018 §5.1): solo en la primera membresía del alumno, si empezó en ese mes a partir del día de
     * corte. Ese mes se bonifica entero. Día de corte 0 = el gimnasio no usa esta regla.
     */
    public static boolean esIngresoTardio(boolean primeraMembresia, LocalDate desde, String periodo, int diaCorte) {
        return diaCorte > 0 && primeraMembresia && YearMonth.from(desde).equals(YearMonth.parse(periodo)) && desde.getDayOfMonth() >= diaCorte;
    }

    /** El recargo de un medio de pago (ej. crédito 10 %) sobre lo que se cobra. */
    public static BigDecimal recargoDelMedio(BigDecimal monto, BigDecimal porcentaje) {
        return porcentaje == null || porcentaje.signum() == 0 ? BigDecimal.ZERO.setScale(2) : porcentaje(monto, porcentaje);
    }

    /** El vencimiento de la cuota de un mes: el día configurado (o el último del mes si es más corto). */
    public static LocalDate vencimiento(String periodo, int diaVencimiento) {
        YearMonth mes = YearMonth.parse(periodo);
        return mes.atDay(Math.min(diaVencimiento, mes.lengthOfMonth()));
    }

    public static String periodo(LocalDate fecha) {
        return YearMonth.from(fecha).toString();
    }

    private static BigDecimal porcentaje(BigDecimal sobre, BigDecimal porcentaje) {
        return sobre.multiply(porcentaje).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal redondear(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }
}
