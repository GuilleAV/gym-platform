package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Validación de lo que se carga al crear un plan o un precio (unitario). */
class DatosPlanTest {

    private static final BigDecimal PRECIO = new BigDecimal("30000");

    @Test
    void unMensualYUnPaqueteBienCargadosNoTienenErrores() {
        assertThat(new DatosPlan("Libre", null, "mensual", null, null, PRECIO, null).errores()).isEmpty();
        assertThat(new DatosPlan("Personalizado 8", "Con profesor", "PAQUETE", 8, 45, PRECIO, null).errores()).isEmpty();
    }

    @Test
    void elTipoSeNormalizaYSoloAceptaLosDos() {
        assertThat(new DatosPlan("x", null, " paquete ", 1, 1, PRECIO, null).tipoNormalizado()).isEqualTo("PAQUETE");
        assertThat(new DatosPlan("x", null, "anual", null, null, PRECIO, null).errores()).contains("tipo: MENSUAL o PAQUETE");
        assertThat(new DatosPlan("x", null, null, null, null, PRECIO, null).errores()).contains("tipo: MENSUAL o PAQUETE");
    }

    @Test
    void unMensualNoLlevaClasesYUnPaqueteSi() {
        assertThat(new DatosPlan("x", null, "MENSUAL", 8, null, PRECIO, null).errores())
                .contains("clases y vigenciaDias: solo para planes de tipo PAQUETE");
        assertThat(new DatosPlan("x", null, "PAQUETE", null, 0, PRECIO, null).errores())
                .contains("clases: de 1 a 999", "vigenciaDias: de 1 a 3660");
        assertThat(new DatosPlan("x", null, "PAQUETE", 1000, 3661, PRECIO, null).errores())
                .contains("clases: de 1 a 999", "vigenciaDias: de 1 a 3660");
    }

    @Test
    void nombreYDescripcionTienenLimites() {
        assertThat(new DatosPlan(" ", null, "MENSUAL", null, null, PRECIO, null).errores()).contains("nombre: obligatorio");
        assertThat(new DatosPlan("n".repeat(81), "d".repeat(501), "MENSUAL", null, null, PRECIO, null).errores())
                .contains("nombre: hasta 80 caracteres", "descripcion: hasta 500 caracteres");
        assertThat(new DatosPlan.Textos("", null).errores()).containsExactly("nombre: obligatorio");
    }

    @Test
    void elPrecioEsPositivoConHastaDosDecimalesYEntraEnLaColumna() {
        assertThat(precio("0")).contains("precio: mayor que cero");
        assertThat(precio("-1")).contains("precio: mayor que cero");
        assertThat(precio("100.005")).contains("precio: hasta 2 decimales");
        assertThat(precio("10000000000")).contains("precio: demasiado grande");
        assertThat(precio("9999999999.99")).isEmpty();
        // Ceros de más al final no son decimales de verdad.
        assertThat(precio("100.500")).isEmpty();
        assertThat(new DatosPrecio(null, LocalDate.now()).errores()).containsExactly("precio: obligatorio");
    }

    @Test
    void unPrecioNuevoSiempreDiceDesdeCuando() {
        assertThat(new DatosPrecio(PRECIO, null).errores()).containsExactly("vigenteDesde: obligatorio");
    }

    private static java.util.List<String> precio(String valor) {
        return new DatosPrecio(new BigDecimal(valor), LocalDate.now()).errores();
    }
}
