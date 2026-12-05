package com.gimnasio.inscripcion.antirrobots;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import com.gimnasio.plataforma.BaseDelGimnasio;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Desafío antirrobots ALTCHA (ADR-0010): una "prueba de trabajo". Le damos al navegador un problema que cuesta
 * resolver (encontrar un número cuyo hash SHA-256 empiece con "0000", unos 65.000 intentos) y es instantáneo de
 * comprobar. A una persona le cuesta uno o dos segundos una sola vez; a un robot que quiere mandar miles de
 * formularios, miles de veces eso.
 *
 * <p>Implementa el protocolo v2 del widget {@code altcha} 3.x con el algoritmo SHA-256:</p>
 * <ul>
 *   <li><b>Desafío:</b> {@code parameters} (algoritmo, costo, vencimiento, largo, prefijo, nonce y salt al azar) +
 *       {@code signature} = HMAC-SHA256(clave, JSON de los parámetros con las claves ordenadas). La firma impide
 *       que el navegador cambie la dificultad o el vencimiento.</li>
 *   <li><b>Solución:</b> un contador tal que SHA-256(salt ‖ nonce ‖ contador en 4 bytes) empiece con el prefijo.</li>
 *   <li><b>Una sola vez:</b> cada desafío usado se anota en {@code desafio_usado} de la base del gimnasio.</li>
 * </ul>
 *
 * <p>Probado contra un vector generado con la librería oficial ({@code AltchaTest}): si el widget cambia el
 * protocolo, ese test lo avisa.</p>
 */
@Component
@EnableConfigurationProperties(PropiedadesAltcha.class)
public class Altcha {

    private static final Logger LOG = LoggerFactory.getLogger(Altcha.class);
    private static final String ALGORITMO = "SHA-256";
    private static final int LARGO_CLAVE = 32;
    private static final int COSTO = 1;
    private static final int LARGO_MAXIMO_PAYLOAD = 4096;
    private static final long CONTADOR_MAXIMO = 0xFFFF_FFFFL;
    private static final Pattern HEX_PAR = Pattern.compile("^(?:[0-9a-f]{2})+$");
    private static final Pattern HEX = Pattern.compile("^[0-9a-f]{1,64}$");
    private static final int BORRADO_POR_VEZ = 100;

    private final SecretKeySpec clave;
    private final String prefijo;
    private final long vigenciaSegundos;
    private final Clock reloj;
    private final JsonMapper json;
    private final BaseDelGimnasio base;
    private final SecureRandom azar = new SecureRandom();

    Altcha(PropiedadesAltcha propiedades, Clock reloj, JsonMapper json, BaseDelGimnasio base) {
        String secreto = propiedades.clave();
        if (secreto == null || secreto.isBlank()) {
            byte[] bytes = new byte[32];
            azar.nextBytes(bytes);
            secreto = HexFormat.of().formatHex(bytes);
            LOG.warn("GYM_ALTCHA_CLAVE no está configurada: se generó una al azar. Con más de un servidor, fijala.");
        }
        this.clave = new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.prefijo = propiedades.prefijo();
        this.vigenciaSegundos = propiedades.vigencia().toSeconds();
        this.reloj = reloj;
        this.json = json;
        this.base = base;
    }

    /** Un desafío nuevo, firmado. Es lo que pide el widget antes de empezar a calcular. */
    public Map<String, Object> desafio() {
        Map<String, Object> parametros = new TreeMap<>(); // TreeMap: claves ordenadas, como el JSON "canónico"
        parametros.put("algorithm", ALGORITMO);
        parametros.put("cost", COSTO);
        parametros.put("expiresAt", reloj.millis() / 1000 + vigenciaSegundos);
        parametros.put("keyLength", LARGO_CLAVE);
        parametros.put("keyPrefix", prefijo);
        parametros.put("nonce", hexAlAzar(16));
        parametros.put("salt", hexAlAzar(16));
        return Map.of("parameters", parametros, "signature", firmar(parametros));
    }

    /**
     * ¿La solución es válida y el desafío no se había usado? Lo anota como usado: una segunda llamada con el
     * mismo payload devuelve false. Cualquier cosa mal formada devuelve false, nunca una excepción.
     */
    public boolean verificar(String payload) {
        Long expira = solucionValida(payload, reloj.millis() / 1000);
        if (expira == null) {
            return false;
        }
        long ahora = reloj.millis();
        base.jdbc().update("DELETE FROM desafio_usado WHERE expira_ms < ? LIMIT " + BORRADO_POR_VEZ, ahora);
        try {
            base.jdbc().update("INSERT INTO desafio_usado (firma, expira_ms) VALUES (?, ?)", sha256Hex(payloadFirma(payload)),
                    expira * 1000);
            return true;
        } catch (DuplicateKeyException yaUsado) {
            return false;
        }
    }

    /**
     * Comprueba firma, vencimiento y solución, sin tocar la base. Devuelve el vencimiento (segundos) si todo está
     * bien, o null. Separado para poder probarlo con el vector oficial sin base de datos.
     */
    Long solucionValida(String payload, long ahoraSegundos) {
        if (payload == null || payload.isBlank() || payload.length() > LARGO_MAXIMO_PAYLOAD) {
            return null;
        }
        try {
            JsonNode raiz = json.readTree(Base64.getDecoder().decode(payload.strip()));
            JsonNode parametros = raiz.path("challenge").path("parameters");
            String firma = raiz.path("challenge").path("signature").asString("");
            JsonNode solucion = raiz.path("solution");
            if (!parametros.isObject() || firma.isEmpty() || !solucion.isObject()) {
                return null;
            }
            // 1. Vencimiento.
            long expira = parametros.path("expiresAt").asLong(0);
            if (expira <= ahoraSegundos) {
                return null;
            }
            // 2. Firma: los parámetros son los que dimos nosotros (nadie bajó la dificultad ni estiró el vencimiento).
            Map<String, Object> ordenados = json.convertValue(parametros, TreeMap.class);
            if (!MessageDigest.isEqual(firmar(ordenados).getBytes(StandardCharsets.US_ASCII),
                    firma.toLowerCase().getBytes(StandardCharsets.US_ASCII))) {
                return null;
            }
            String prefijoFirmado = parametros.path("keyPrefix").asString("");
            if (!ALGORITMO.equals(parametros.path("algorithm").asString("")) || !HEX.matcher(prefijoFirmado).matches()) {
                return null;
            }
            int costo = Math.max(1, parametros.path("cost").asInt(1));
            int largo = parametros.path("keyLength").asInt(LARGO_CLAVE);
            if (costo > 1000 || largo < 1 || largo > 32) {
                return null;
            }
            // 3. La solución: contador entero de 32 bits sin signo y clave en hexadecimal.
            JsonNode contadorNodo = solucion.path("counter");
            String claveDerivada = solucion.path("derivedKey").asString("");
            if (!contadorNodo.isIntegralNumber() || !HEX_PAR.matcher(claveDerivada).matches()) {
                return null;
            }
            long contador = contadorNodo.asLong();
            if (contador < 0 || contador > CONTADOR_MAXIMO) {
                return null;
            }
            String calculada = HexFormat.of().formatHex(derivar(
                    HexFormat.of().parseHex(parametros.path("salt").asString("")),
                    HexFormat.of().parseHex(parametros.path("nonce").asString("")), contador, costo, largo));
            boolean coincide = MessageDigest.isEqual(calculada.getBytes(StandardCharsets.US_ASCII),
                    claveDerivada.getBytes(StandardCharsets.US_ASCII));
            return coincide && calculada.startsWith(prefijoFirmado) ? expira : null;
        } catch (JacksonException | IllegalArgumentException | ClassCastException e) {
            return null; // base64 o JSON roto, hex inválido: no es una solución
        }
    }

    /** SHA-256(salt ‖ nonce ‖ contador big-endian de 4 bytes), repetido "costo" veces, recortado al largo. */
    private static byte[] derivar(byte[] salt, byte[] nonce, long contador, int costo, int largo) {
        MessageDigest sha = sha256();
        ByteBuffer entrada = ByteBuffer.allocate(salt.length + nonce.length + 4);
        entrada.put(salt).put(nonce).putInt((int) contador);
        byte[] resumen = sha.digest(entrada.array());
        for (int i = 1; i < costo; i++) {
            resumen = sha.digest(resumen);
        }
        return java.util.Arrays.copyOf(resumen, largo);
    }

    /** La firma del desafío identifica al desafío: es lo que se anota como "usado". */
    private String payloadFirma(String payload) {
        return json.readTree(Base64.getDecoder().decode(payload.strip())).path("challenge").path("signature").asString("");
    }

    private String firmar(Map<String, Object> parametros) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(clave);
            return HexFormat.of().formatHex(mac.doFinal(json.writeValueAsBytes(parametros)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("La JVM no tiene HmacSHA256", e);
        }
    }

    private String hexAlAzar(int bytes) {
        byte[] b = new byte[bytes];
        azar.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    private static String sha256Hex(String texto) {
        return HexFormat.of().formatHex(sha256().digest(texto.getBytes(StandardCharsets.UTF_8)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
