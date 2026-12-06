package com.gimnasio.kiosco;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Lo que abre el PIN en una tablet (ADR-0016 §5): ver la rutina y anotar series, sin contraseña. Dura
 * {@link #SIN_USO} sin tocar nada o {@link #MAXIMO} en total: si el alumno se va y deja la tablet abierta, el
 * siguiente no puede anotar en su nombre.
 *
 * <p>El token viaja en un header (no en una cookie) y vive solo en la memoria de la página del kiosco: al recargar o
 * cerrar, se pierde.</p>
 */
@Service
public class Autorizaciones {

    public static final Duration SIN_USO = Duration.ofMinutes(2);
    public static final Duration MAXIMO = Duration.ofMinutes(15);

    private final BaseDelGimnasio base;
    private final Clock reloj;

    public Autorizaciones(BaseDelGimnasio base, Clock reloj) {
        this.base = base;
        this.reloj = reloj;
    }

    /** Abre una autorización nueva y cierra las anteriores de esa tablet (una persona por vez). */
    public String abrir(long alumnoId, long terminalId) {
        String token = Tokens.nuevo();
        long ahora = reloj.millis();
        base.enTransaccion(() -> {
            base.jdbc().update("DELETE FROM autorizacion_kiosco WHERE terminal_id = ? OR creada_ms < ?", terminalId,
                    ahora - MAXIMO.toMillis());
            base.jdbc().update("""
                    INSERT INTO autorizacion_kiosco (hash_token, alumno_id, terminal_id, creada_ms, ultimo_uso_ms)
                    VALUES (?, ?, ?, ?, ?)""", Tokens.sha256(token), alumnoId, terminalId, ahora, ahora);
            return null;
        });
        return token;
    }

    /** El alumno de la autorización, si sigue vigente EN ESA TABLET. Cada uso la extiende otros 2 minutos. */
    public Optional<Long> validar(String token, long terminalId) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return Optional.empty();
        }
        long ahora = reloj.millis();
        int filas = base.jdbc().update("""
                UPDATE autorizacion_kiosco SET ultimo_uso_ms = ?
                WHERE hash_token = ? AND terminal_id = ? AND ultimo_uso_ms > ? AND creada_ms > ?""",
                ahora, Tokens.sha256(token), terminalId, ahora - SIN_USO.toMillis(), ahora - MAXIMO.toMillis());
        if (filas == 0) {
            return Optional.empty();
        }
        return base.jdbc().queryForList("SELECT alumno_id FROM autorizacion_kiosco WHERE hash_token = ?", Long.class,
                Tokens.sha256(token)).stream().findFirst();
    }

    public void cerrar(String token) {
        if (token != null && token.length() <= 100) {
            base.jdbc().update("DELETE FROM autorizacion_kiosco WHERE hash_token = ?", Tokens.sha256(token));
        }
    }
}
