package com.gimnasio.inscripcion.antirrobots;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/** Hace lo que el widget en el navegador: busca el contador y arma el payload. Solo para los tests. */
public final class SolucionadorAltcha {

    private SolucionadorAltcha() {
    }

    @SuppressWarnings("unchecked")
    public static String resolver(Map<String, Object> desafio, JsonMapper json) {
        Map<String, Object> p = (Map<String, Object>) desafio.get("parameters");
        byte[] salt = HexFormat.of().parseHex((String) p.get("salt"));
        byte[] nonce = HexFormat.of().parseHex((String) p.get("nonce"));
        String prefijo = (String) p.get("keyPrefix");
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (long contador = 0; contador <= 0xFFFF_FFFFL; contador++) {
                ByteBuffer entrada = ByteBuffer.allocate(salt.length + nonce.length + 4);
                entrada.put(salt).put(nonce).putInt((int) contador);
                String clave = HexFormat.of().formatHex(sha.digest(entrada.array()));
                if (clave.startsWith(prefijo)) {
                    String payload = json.writeValueAsString(Map.of("challenge", desafio,
                            "solution", Map.of("counter", contador, "derivedKey", clave)));
                    return Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("sin solución");
    }
}
