package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.gimnasio.comercial.HistorialDePrecios.Tramo;

/** COM-02: cuánto vale un plan en cada fecha. Unitario: sin base ni Spring. */
class HistorialDePreciosTest {

    private static final LocalDate ENERO = LocalDate.of(2027, 1, 1);
    private static final LocalDate MARZO = LocalDate.of(2027, 3, 1);
    private static final LocalDate JUNIO = LocalDate.of(2027, 6, 1);

    private final HistorialDePrecios historial = new HistorialDePrecios(List.of(
            // Desordenados a propósito: el historial no depende del orden en que vienen de la base.
            new Tramo(3, new BigDecimal("36000.00"), JUNIO),
            new Tramo(1, new BigDecimal("30000.00"), ENERO),
            new Tramo(2, new BigDecimal("33000.00"), MARZO)));

    @Test
    void elPrecioEsElDelUltimoTramoQueYaEmpezo() {
        assertThat(historial.precioEn(LocalDate.of(2027, 2, 15))).contains(new BigDecimal("30000.00"));
        assertThat(historial.precioEn(LocalDate.of(2027, 5, 31))).contains(new BigDecimal("33000.00"));
        assertThat(historial.precioEn(LocalDate.of(2030, 1, 1))).contains(new BigDecimal("36000.00"));
    }

    @Test
    void elDiaDeInicioYaRigeElPrecioNuevo() {
        assertThat(historial.precioEn(MARZO)).contains(new BigDecimal("33000.00"));
        assertThat(historial.precioEn(MARZO.minusDays(1))).contains(new BigDecimal("30000.00"));
    }

    @Test
    void antesDelPrimerTramoNoHayPrecio() {
        assertThat(historial.precioEn(ENERO.minusDays(1))).isEmpty();
        assertThat(new HistorialDePrecios(List.of()).precioEn(ENERO)).isEmpty();
    }

    @Test
    void elProximoEsElPrimerTramoFuturo() {
        assertThat(historial.proximoDespuesDe(LocalDate.of(2027, 2, 1))).map(Tramo::id).contains(2L);
        // El día del cambio, ese tramo ya rige: el próximo es el siguiente.
        assertThat(historial.proximoDespuesDe(MARZO)).map(Tramo::id).contains(3L);
        assertThat(historial.proximoDespuesDe(JUNIO)).isEmpty();
    }

    @Test
    void unTramoRigeDesdeSuDiaDeInicio() {
        Tramo marzo = historial.vigenteEn(MARZO).orElseThrow();
        assertThat(HistorialDePrecios.yaRige(marzo, MARZO)).isTrue();
        assertThat(HistorialDePrecios.yaRige(marzo, MARZO.minusDays(1))).isFalse();
    }

    @Test
    void quienArmaElHistorialNoPuedeCambiarloDespues() {
        List<Tramo> lista = new ArrayList<>(List.of(new Tramo(1, BigDecimal.TEN, ENERO)));
        HistorialDePrecios copia = new HistorialDePrecios(lista);
        lista.add(new Tramo(2, BigDecimal.ONE, MARZO));
        assertThat(copia.tramos()).hasSize(1);
    }
}
