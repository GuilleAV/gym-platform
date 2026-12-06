package com.gimnasio.kiosco;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** ADR-0016 §2: qué PIN se acepta y cuánto dura el bloqueo. */
class PinesDeKioscoTest {

    @ParameterizedTest
    @ValueSource(strings = {"000000", "111111", "123456", "234567", "987654", "654321", "121212", "123123", "909090"})
    void rechazaLosPinesQueSeAdivinanPrimero(String pin) {
        assertThat(PinesDeKiosco.errores(pin)).singleElement().asString().contains("fácil");
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "1234567", "12a456", "", " 482915"})
    void exigeSeisNumeros(String pin) {
        assertThat(PinesDeKiosco.errores(pin)).singleElement().asString().contains("6 números");
    }

    @ParameterizedTest
    @ValueSource(strings = {"482915", "739164", "102938", "550213"})
    void aceptaPinesComunes(String pin) {
        assertThat(PinesDeKiosco.errores(pin)).isEmpty();
    }

    @Test
    void elBloqueoEmpiezaEnElQuintoFalloYSeDuplicaHastaUnaHora() {
        assertThat(PinesDeKiosco.bloqueoAlumno(4)).isZero();
        assertThat(PinesDeKiosco.bloqueoAlumno(5)).isEqualTo(60_000);
        assertThat(PinesDeKiosco.bloqueoAlumno(6)).isEqualTo(120_000);
        assertThat(PinesDeKiosco.bloqueoAlumno(7)).isEqualTo(240_000);
        assertThat(PinesDeKiosco.bloqueoAlumno(50)).isEqualTo(3_600_000);
    }

    @Test
    void elAliasEsCortoYSinCaracteresRaros() {
        assertThat(PinesDeKiosco.erroresDeAlias("Lu G.")).isEmpty();
        assertThat(PinesDeKiosco.erroresDeAlias("Ñandú")).isEmpty();
        assertThat(PinesDeKiosco.erroresDeAlias("<script>")).isNotEmpty();
        assertThat(PinesDeKiosco.erroresDeAlias("a")).isNotEmpty();
        assertThat(PinesDeKiosco.erroresDeAlias("x".repeat(21))).isNotEmpty();
    }
}
