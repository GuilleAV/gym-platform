package com.gimnasio.kiosco;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Tokens al azar y su SHA-256 (en la base solo se guarda el hash). */
final class Tokens {

    private static final SecureRandom AZAR = new SecureRandom();
    /** Sin letras que se confunden al tipear en una tablet (O/0, I/1, L). */
    private static final String ALFABETO_CODIGO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    private Tokens() {
    }

    /** 32 bytes al azar, en Base64 apto para URL. */
    static String nuevo() {
        byte[] bytes = new byte[32];
        AZAR.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 8 caracteres fáciles de tipear: 31^8 ≈ 850 mil millones de combinaciones, y vence en 10 minutos. */
    static String codigo() {
        StringBuilder codigo = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            codigo.append(ALFABETO_CODIGO.charAt(AZAR.nextInt(ALFABETO_CODIGO.length())));
        }
        return codigo.toString();
    }

    static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
