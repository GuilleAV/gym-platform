package com.gimnasio.inscripcion.antirrobots;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/**
 * El desafío antirrobots (ADR-0010), sin base de datos. El "uso único" se prueba en InscripcionPublicaIT.
 *
 * <p>El vector lo generó la librería oficial ({@code altcha} 3.8.0, {@code createChallenge} + {@code solveChallenge}
 * con SHA-256, costo 1, prefijo "00"). Si este test pasa, nuestro backend acepta lo que arma el widget real.</p>
 */
class AltchaTest {

    private static final String CLAVE_DEL_VECTOR = "clave-de-prueba-para-vectores-0123456789";
    /** Lo que mandaría el widget: {challenge: {parameters, signature}, solution: {counter, derivedKey, time}} en base64. */
    private static final String PAYLOAD_OFICIAL = "eyJjaGFsbGVuZ2UiOnsicGFyYW1ldGVycyI6eyJhbGdvcml0aG0iOiJTSEEtMjU2IiwiY29zdCI6MSwiZXhwaXJlc0F0Ijo0MTAyNDQ0ODAwLCJrZXlMZW5ndGgiOjMyLCJrZXlQcmVmaXgiOiIwMCIsIm5vbmNlIjoiYjliNzAxMTEwNDQ0NGU2ZTg2OGE2ZDIwMDg1ODBiYTkiLCJzYWx0IjoiNzcyMTg1NzY3MWJiNWFhNmVmZDUxMjRiMmRjOTBiYjIifSwic2lnbmF0dXJlIjoiNDQ0MjA2NjI3NGQwOWYzYjEzNjMzYWQ5NjU2YjU3NDM4MDZkMDU3YWFiNWQ4ODdlN2U3NWZlZTI0OTgzZThhZiJ9LCJzb2x1dGlvbiI6eyJjb3VudGVyIjo2MjEsImRlcml2ZWRLZXkiOiIwMGE3MjY4MGFlZjNlY2I5OTBiNTIxMTNmOGU3OTg1ZTE2OWI4ZTVlZGRkNDYxMTVhMzlkMDJhN2NhYmUwODc0IiwidGltZSI6MjEuNH19";
    private static final long HOY = Instant.parse("2026-12-05T12:00:00Z").getEpochSecond();

    private final JsonMapper json = JsonMapper.builder().build();
    private final Clock reloj = Clock.fixed(Instant.ofEpochSecond(HOY), ZoneOffset.UTC);

    private Altcha altcha(String clave, String prefijo) {
        return new Altcha(new PropiedadesAltcha(clave, prefijo, Duration.ofMinutes(10)), reloj, json, null);
    }

    @Test
    void aceptaUnaSolucionHechaConLaLibreriaOficial() {
        assertThat(altcha(CLAVE_DEL_VECTOR, "00").solucionValida(PAYLOAD_OFICIAL, HOY)).isEqualTo(4102444800L);
    }

    @Test
    void conOtraClaveLaFirmaNoCoincide() {
        assertThat(altcha("otra-clave-cualquiera-de-32-caracteres", "00").solucionValida(PAYLOAD_OFICIAL, HOY)).isNull();
    }

    @Test
    void unDesafioVencidoNoSirve() {
        assertThat(altcha(CLAVE_DEL_VECTOR, "00").solucionValida(PAYLOAD_OFICIAL, 4102444800L)).isNull();
    }

    @Test
    void cambiarLaDificultadOElContadorRompeLaVerificacion() {
        String texto = decodificar(PAYLOAD_OFICIAL);
        Altcha a = altcha(CLAVE_DEL_VECTOR, "00");
        // Bajar la dificultad: la firma ya no coincide.
        assertThat(a.solucionValida(codificar(texto.replace("\"keyPrefix\":\"00\"", "\"keyPrefix\":\"\"")), HOY)).isNull();
        // Otro contador con la misma clave derivada: no es la solución.
        assertThat(a.solucionValida(codificar(texto.replace("\"counter\":621", "\"counter\":622")), HOY)).isNull();
        // Un contador que no es entero, o negativo.
        assertThat(a.solucionValida(codificar(texto.replace("\"counter\":621", "\"counter\":\"621\"")), HOY)).isNull();
        assertThat(a.solucionValida(codificar(texto.replace("\"counter\":621", "\"counter\":-1")), HOY)).isNull();
    }

    @Test
    void cualquierCosaMalFormadaDevuelveNullSinExcepciones() {
        Altcha a = altcha(CLAVE_DEL_VECTOR, "00");
        for (String basura : new String[] {null, "", "   ", "no-es-base64!!", codificar("no es json"), codificar("{}"),
                codificar("[]"), codificar("{\"challenge\":1,\"solution\":2}"), "A".repeat(5000)}) {
            assertThat(a.solucionValida(basura, HOY)).as("payload: %s", basura).isNull();
        }
    }

    @Test
    void unDesafioNuevoSeResuelveYSeVerifica() {
        Altcha a = altcha("clave-para-el-test-de-ida-y-vuelta-0123", "000");
        Map<String, Object> desafio = a.desafio();
        String payload = SolucionadorAltcha.resolver(desafio, json);
        assertThat(a.solucionValida(payload, HOY)).isEqualTo(HOY + 600);
    }

    @Test
    void sinClaveConfiguradaGeneraUnaYFuncionaIgual() {
        Altcha a = altcha("", "0");
        assertThat(a.solucionValida(SolucionadorAltcha.resolver(a.desafio(), json), HOY)).isNotNull();
    }

    private static String decodificar(String base64) {
        return new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
    }

    private static String codificar(String texto) {
        return Base64.getEncoder().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }
}
