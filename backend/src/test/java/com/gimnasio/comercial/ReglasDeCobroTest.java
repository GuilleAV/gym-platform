package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.gimnasio.comercial.ReglasDeCobro.TipoValor;
import com.gimnasio.comercial.ReglasDeCobro.Tramo;

/** Las reglas de plata de las cuotas (ADR-0018 §5 y §6). Unitario. */
class ReglasDeCobroTest {

    private static final BigDecimal BASE = new BigDecimal("30000.00");
    private static final List<Tramo> ESCALONADO = ReglasDeCobro.leerTramos("11:PORCENTAJE:10;20:PORCENTAJE:20");
    private static final LocalDate VENCE = LocalDate.of(2027, 3, 10);

    private static BigDecimal recargo(LocalDate pago, boolean vino) {
        return ReglasDeCobro.recargo(BASE, "2027-03", VENCE, pago, vino, ESCALONADO);
    }

    @Test
    void sinRecargoSiPagaHastaElVencimiento() {
        assertThat(recargo(LocalDate.of(2027, 3, 10), true)).isEqualByComparingTo("0");
        assertThat(recargo(LocalDate.of(2027, 3, 5), true)).isEqualByComparingTo("0");
    }

    @Test
    void sinRecargoSiNoVinoDespuesDelVencimientoAunquePagueTarde() {
        assertThat(recargo(LocalDate.of(2027, 3, 25), false)).isEqualByComparingTo("0");
    }

    @Test
    void elRecargoEsElDelUltimoTramoQueYaLlego() {
        assertThat(recargo(LocalDate.of(2027, 3, 11), true)).isEqualByComparingTo("3000.00");
        assertThat(recargo(LocalDate.of(2027, 3, 19), true)).isEqualByComparingTo("3000.00");
        assertThat(recargo(LocalDate.of(2027, 3, 20), true)).isEqualByComparingTo("6000.00");
        // Pagado al mes siguiente: el último tramo.
        assertThat(recargo(LocalDate.of(2027, 4, 2), true)).isEqualByComparingTo("6000.00");
    }

    @Test
    void unTramoPuedeSerMontoFijoYSeCalculaSobreLoQueFalta() {
        List<Tramo> fijo = ReglasDeCobro.leerTramos("15:MONTO:2500");
        assertThat(ReglasDeCobro.recargo(new BigDecimal("1000"), "2027-03", VENCE, LocalDate.of(2027, 3, 16), true, fijo))
                .isEqualByComparingTo("2500.00");
        // Porcentaje sobre el saldo, no sobre la base.
        assertThat(ReglasDeCobro.recargo(new BigDecimal("15000"), "2027-03", VENCE, LocalDate.of(2027, 3, 12), true,
                ESCALONADO)).isEqualByComparingTo("1500.00");
        assertThat(ReglasDeCobro.recargo(BigDecimal.ZERO, "2027-03", VENCE, LocalDate.of(2027, 3, 25), true, ESCALONADO))
                .isEqualByComparingTo("0");
    }

    @Test
    void unDia31EnUnMesCortoCuentaComoElUltimoDia() {
        List<Tramo> finDeMes = ReglasDeCobro.leerTramos("31:PORCENTAJE:5");
        assertThat(ReglasDeCobro.recargo(BASE, "2027-02", LocalDate.of(2027, 2, 10), LocalDate.of(2027, 2, 28), true,
                finDeMes)).isEqualByComparingTo("1500.00");
        assertThat(ReglasDeCobro.vencimiento("2027-02", 30)).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    void losTramosSeLeenYSeEscribenIgual() {
        assertThat(ESCALONADO).extracting(Tramo::dia).containsExactly(11, 20);
        assertThat(ReglasDeCobro.escribirTramos(ESCALONADO)).isEqualTo("11:PORCENTAJE:10;20:PORCENTAJE:20");
        assertThat(ReglasDeCobro.leerTramos("")).isEmpty();
        assertThatThrownBy(() -> ReglasDeCobro.leerTramos("11-10")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void losTramosMalCargadosSeRechazan() {
        assertThat(ReglasDeCobro.erroresDeTramos(List.of(new Tramo(0, TipoValor.PORCENTAJE, BigDecimal.TEN),
                new Tramo(12, TipoValor.PORCENTAJE, new BigDecimal("101")), new Tramo(12, TipoValor.MONTO, BigDecimal.ONE))))
                .contains("recargoTramos: el día va de 1 a 31", "recargoTramos: un porcentaje va hasta 100",
                        "recargoTramos: hay dos tramos el mismo día");
    }

    @Test
    void unaBonificacionNuncaDejaLaCuotaNegativa() {
        assertThat(ReglasDeCobro.bonificacion(BASE, BASE, TipoValor.PORCENTAJE, new BigDecimal("50")))
                .isEqualByComparingTo("15000.00");
        assertThat(ReglasDeCobro.bonificacion(BASE, new BigDecimal("5000"), TipoValor.PORCENTAJE, new BigDecimal("50")))
                .isEqualByComparingTo("5000.00");
        assertThat(ReglasDeCobro.bonificacion(BASE, BASE, TipoValor.MONTO, new BigDecimal("40000")))
                .isEqualByComparingTo("30000.00");
        assertThat(ReglasDeCobro.bonificacion(BASE, BigDecimal.ZERO, TipoValor.MONTO, BigDecimal.TEN))
                .isEqualByComparingTo("0");
    }

    @Test
    void ingresoTardioSoloEnLaPrimeraMembresiaDesdeElDiaDeCorte() {
        assertThat(ReglasDeCobro.esIngresoTardio(true, LocalDate.of(2027, 3, 20), "2027-03", 20)).isTrue();
        assertThat(ReglasDeCobro.esIngresoTardio(true, LocalDate.of(2027, 3, 19), "2027-03", 20)).isFalse();
        assertThat(ReglasDeCobro.esIngresoTardio(false, LocalDate.of(2027, 3, 25), "2027-03", 20)).isFalse();
        // Empezó en otro mes: no aplica a este.
        assertThat(ReglasDeCobro.esIngresoTardio(true, LocalDate.of(2027, 2, 25), "2027-03", 20)).isFalse();
        // Día de corte 0: el gimnasio no usa la regla.
        assertThat(ReglasDeCobro.esIngresoTardio(true, LocalDate.of(2027, 3, 31), "2027-03", 0)).isFalse();
    }

    @Test
    void elRecargoDelMedioYElRedondeo() {
        assertThat(ReglasDeCobro.recargoDelMedio(new BigDecimal("33333"), new BigDecimal("10")))
                .isEqualByComparingTo("3333.30");
        assertThat(ReglasDeCobro.recargoDelMedio(new BigDecimal("100.05"), new BigDecimal("10")))
                .isEqualByComparingTo("10.01"); // 10,005 → HALF_UP
        assertThat(ReglasDeCobro.recargoDelMedio(BASE, BigDecimal.ZERO)).isEqualByComparingTo("0");
    }
}
