package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.gimnasio.comercial.Periodo.Estado;

/** Las fechas de una membresía: estado en cada día y superposición (unitario). */
class PeriodoTest {

    private static LocalDate d(int mes, int dia) {
        return LocalDate.of(2027, mes, dia);
    }

    @Test
    void unMensualAbiertoRigeDesdeSuInicioParaSiempre() {
        Periodo abierto = new Periodo(d(3, 1), null, null);
        assertThat(abierto.estadoEn(d(2, 28))).isEqualTo(Estado.PROGRAMADA);
        assertThat(abierto.estadoEn(d(3, 1))).isEqualTo(Estado.VIGENTE);
        assertThat(abierto.estadoEn(d(12, 31))).isEqualTo(Estado.VIGENTE);
        assertThat(abierto.ultimoDia()).isNull();
    }

    @Test
    void conFechaDeFinRigeHastaEseDiaInclusiveYDespuesQuedaTerminado() {
        Periodo cerrado = new Periodo(d(3, 1), null, d(5, 31));
        assertThat(cerrado.estadoEn(d(5, 31))).isEqualTo(Estado.VIGENTE);
        assertThat(cerrado.estadoEn(d(6, 1))).isEqualTo(Estado.TERMINADA);
    }

    @Test
    void unPaqueteVenceSoloYSiSeCortaAntesQuedaTerminado() {
        Periodo paquete = new Periodo(d(3, 1), d(3, 30), null);
        assertThat(paquete.estadoEn(d(3, 30))).isEqualTo(Estado.VIGENTE);
        assertThat(paquete.estadoEn(d(3, 31))).isEqualTo(Estado.VENCIDA);

        Periodo cortado = new Periodo(d(3, 1), d(3, 30), d(3, 10));
        assertThat(cortado.ultimoDia()).isEqualTo(d(3, 10));
        assertThat(cortado.estadoEn(d(3, 11))).isEqualTo(Estado.TERMINADA);
        // Cortado el mismo día del vencimiento: es un vencimiento natural.
        assertThat(new Periodo(d(3, 1), d(3, 30), d(3, 30)).estadoEn(d(4, 1))).isEqualTo(Estado.VENCIDA);
    }

    @Test
    void dosAbiertosSiempreSeSuperponen() {
        assertThat(new Periodo(d(1, 1), null, null).seSuperponeCon(new Periodo(d(9, 1), null, null))).isTrue();
    }

    @Test
    void unoQueTerminaElDiaAnteriorNoSeSuperpone() {
        Periodo viejo = new Periodo(d(1, 1), null, d(2, 28));
        assertThat(viejo.seSuperponeCon(new Periodo(d(3, 1), null, null))).isFalse();
        assertThat(new Periodo(d(3, 1), null, null).seSuperponeCon(viejo)).isFalse();
        // Compartir un solo día ya es superponerse.
        assertThat(viejo.seSuperponeCon(new Periodo(d(2, 28), null, null))).isTrue();
    }

    @Test
    void unoProgramadoParaDespuesDeOtroCerradoNoSeSuperpone() {
        assertThat(new Periodo(d(1, 1), null, d(1, 31)).seSuperponeCon(new Periodo(d(5, 1), null, d(5, 31)))).isFalse();
        assertThat(new Periodo(d(1, 1), null, d(6, 30)).seSuperponeCon(new Periodo(d(5, 1), null, d(5, 31)))).isTrue();
    }

    @Test
    void elPrimeroDelMes() {
        assertThat(Periodo.primeroDelMes(d(3, 17))).isEqualTo(d(3, 1));
    }
}
