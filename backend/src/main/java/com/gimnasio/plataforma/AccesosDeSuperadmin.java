package com.gimnasio.plataforma;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Los pases de "Entrar a Gym X" (ADR-0003 §2): el superadmin entra a cualquier gimnasio sin romper el aislamiento.
 *
 * <ol>
 *   <li>En el panel, {@link #emitir} crea un token de un solo uso, válido {@link #VIGENCIA 60 segundos}, atado a UN
 *       gimnasio. En el catálogo se guarda solo su SHA-256.</li>
 *   <li>El navegador va al dominio de ese gimnasio y {@link #canjear} lo cambia por una sesión en la base del
 *       gimnasio. El canje solo funciona si el gimnasio del dominio es el del token.</li>
 * </ol>
 *
 * <p><b>Por qué no "elegir el gimnasio" desde el panel:</b> si un endpoint de gimnasio recibiera "trabajá en el
 * gimnasio 7", un error de autorización bastaría para mezclar datos. Con el pase, el gimnasio sigue saliendo del
 * dominio, como en cualquier otro request.</p>
 */
@Component
public class AccesosDeSuperadmin {

    public static final Duration VIGENCIA = Duration.ofSeconds(60);

    /** Quién canjeó el pase y con qué rol entra: SUPERADMIN (acceso total) o DISENADOR (solo diseñar, ADR-0009 §5). */
    public record Pase(String email, String rol) {
    }
    private static final int BYTES_TOKEN = 32;

    private final JdbcTemplate catalogo;
    private final Clock reloj;
    private final SecureRandom azar = new SecureRandom();

    AccesosDeSuperadmin(JdbcTemplate catalogo, Clock reloj) {
        this.catalogo = catalogo;
        this.reloj = reloj;
    }

    /**
     * Desde el panel: crea el pase para entrar al gimnasio. Solo en el contexto del panel.
     *
     * @return el token EN CLARO (va en la redirección y no se guarda en ningún lado)
     */
    public String emitir(long gimnasioId, String superadmin) {
        return emitir(gimnasioId, superadmin, "SUPERADMIN");
    }

    /** Igual, con el rol con que se va a entrar: SUPERADMIN o DISENADOR. */
    public String emitir(long gimnasioId, String email, String rol) {
        if (!"SUPERADMIN".equals(rol) && !"DISENADOR".equals(rol)) {
            throw new IllegalArgumentException("Rol de pase inválido");
        }
        if (!ContextoPanel.enPanel()) {
            throw new IllegalStateException("Los pases de superadmin solo se emiten desde el panel");
        }
        byte[] bytes = new byte[BYTES_TOKEN];
        azar.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long ahora = reloj.millis();
        // Limpieza de a poco, aprovechando cada emisión: los pases viejos no sirven para nada.
        catalogo.update("DELETE FROM acceso_superadmin WHERE expira_ms < ? LIMIT 100", ahora - Duration.ofDays(1).toMillis());
        catalogo.update("""
                INSERT INTO acceso_superadmin (gimnasio_id, superadmin_email, hash_token, creado_ms, expira_ms, rol)
                VALUES (?, ?, ?, ?, ?, ?)""", gimnasioId, email, hash(token), ahora, ahora + VIGENCIA.toMillis(), rol);
        return token;
    }

    /**
     * En el dominio del gimnasio: gasta el pase y devuelve el correo del superadmin, o vacío si no existe, venció, ya
     * se usó o es de OTRO gimnasio. El UPDATE con {@code usado_ms IS NULL} es atómico: dos canjes a la vez del mismo
     * pase, y solo uno gana.
     */
    public Optional<Pase> canjear(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        long gimnasio = ContextoGimnasio.actual().id();
        long ahora = reloj.millis();
        String hash = hash(token);
        int gastados = catalogo.update("""
                UPDATE acceso_superadmin SET usado_ms = ?
                WHERE hash_token = ? AND gimnasio_id = ? AND usado_ms IS NULL AND expira_ms > ?""",
                ahora, hash, gimnasio, ahora);
        if (gastados != 1) {
            return Optional.empty();
        }
        return catalogo.query("SELECT superadmin_email, rol FROM acceso_superadmin WHERE hash_token = ?",
                (fila, n) -> new Pase(fila.getString(1), fila.getString(2)), hash).stream().findFirst();
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
