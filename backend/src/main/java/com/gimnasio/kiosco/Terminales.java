package com.gimnasio.kiosco;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Las tablets autorizadas como kiosco (ADR-0016 §1). Una tablet no es "un navegador cualquiera": se enrola con un
 * código de un solo uso que da el administrador, y desde ahí se identifica con un token largo y revocable.
 */
@Service
public class Terminales {

    public static final Duration VIGENCIA_CODIGO = Duration.ofMinutes(10);
    /** Para no escribir en la base en cada pedido de la tablet: el último uso se actualiza como mucho una vez por minuto. */
    private static final long ACTUALIZAR_USO_CADA_MS = Duration.ofMinutes(1).toMillis();

    public record Terminal(long id, String nombre) {
    }

    /** @param estado PENDIENTE (código sin usar), ACTIVA o REVOCADA */
    public record Resumen(long id, String nombre, String estado, Long ultimoUsoMs, Long creadaMs) {
    }

    /** @param codigo en claro: se muestra una sola vez */
    public record Nueva(long id, String codigo, long venceMs) {
    }

    private final BaseDelGimnasio base;
    private final Auditoria auditoria;
    private final Clock reloj;

    public Terminales(BaseDelGimnasio base, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    public Nueva crear(String nombre, Long actorId, String actor) {
        String codigo = Tokens.codigo();
        long ahora = reloj.millis();
        long vence = ahora + VIGENCIA_CODIGO.toMillis();
        long id = base.enTransaccion(() -> {
            base.jdbc().update("""
                    INSERT INTO terminal_kiosco (nombre, hash_codigo, codigo_vence_ms, creada_por, creada_ms) VALUES (?, ?, ?, ?, ?)""",
                    nombre.strip(), Tokens.sha256(codigo), vence, actorId, ahora);
            long nuevo = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            auditoria.registrar(actor, "TERMINAL_CREADA", "terminal_kiosco", nuevo, null);
            return nuevo;
        });
        return new Nueva(id, codigo, vence);
    }

    /** Un código nuevo para una terminal (si se venció el anterior o hay que volver a enrolar la tablet). */
    public Optional<Nueva> nuevoCodigo(long id, String actor) {
        String codigo = Tokens.codigo();
        long vence = reloj.millis() + VIGENCIA_CODIGO.toMillis();
        int filas = base.jdbc().update("""
                UPDATE terminal_kiosco SET hash_codigo = ?, codigo_vence_ms = ?, hash_token = NULL, enrolada_ms = NULL
                WHERE id = ? AND revocada_ms IS NULL""", Tokens.sha256(codigo), vence, id);
        if (filas == 0) {
            return Optional.empty();
        }
        auditoria.registrar(actor, "TERMINAL_NUEVO_CODIGO", "terminal_kiosco", id, null);
        return Optional.of(new Nueva(id, codigo, vence));
    }

    public List<Resumen> listar() {
        return base.jdbc().query("""
                SELECT id, nombre,
                       CASE WHEN revocada_ms IS NOT NULL THEN 'REVOCADA' WHEN hash_token IS NOT NULL THEN 'ACTIVA' ELSE 'PENDIENTE' END,
                       ultimo_uso_ms, creada_ms
                FROM terminal_kiosco ORDER BY revocada_ms IS NOT NULL, nombre""",
                (rs, n) -> new Resumen(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getObject(4, Long.class),
                        rs.getObject(5, Long.class)));
    }

    /** La tablet deja de funcionar al instante: se borra su token y las autorizaciones que tenía abiertas. */
    public boolean revocar(long id, String actor) {
        return base.enTransaccion(() -> {
            int filas = base.jdbc().update("""
                    UPDATE terminal_kiosco SET revocada_ms = ?, hash_token = NULL, hash_codigo = NULL
                    WHERE id = ? AND revocada_ms IS NULL""", reloj.millis(), id);
            if (filas == 0) {
                return false;
            }
            base.jdbc().update("DELETE FROM autorizacion_kiosco WHERE terminal_id = ?", id);
            auditoria.registrar(actor, "TERMINAL_REVOCADA", "terminal_kiosco", id, null);
            return true;
        });
    }

    /** Canjea el código de enrolamiento por el token de la tablet. Un solo UPDATE: el código sirve una sola vez. */
    public Optional<String> enrolar(String codigo) {
        if (codigo == null) {
            return Optional.empty();
        }
        String limpio = codigo.strip().toUpperCase(Locale.ROOT).replace("-", "").replace(" ", "");
        if (!limpio.matches("[A-Z0-9]{8}")) {
            return Optional.empty();
        }
        String token = Tokens.nuevo();
        long ahora = reloj.millis();
        int filas = base.jdbc().update("""
                UPDATE terminal_kiosco SET hash_token = ?, hash_codigo = NULL, codigo_vence_ms = NULL, enrolada_ms = ?, ultimo_uso_ms = ?
                WHERE hash_codigo = ? AND codigo_vence_ms > ? AND revocada_ms IS NULL""",
                Tokens.sha256(token), ahora, ahora, Tokens.sha256(limpio), ahora);
        if (filas == 0) {
            return Optional.empty();
        }
        Long id = base.jdbc().queryForObject("SELECT id FROM terminal_kiosco WHERE hash_token = ?", Long.class,
                Tokens.sha256(token));
        auditoria.registrar("terminal:" + id, "TERMINAL_ENROLADA", "terminal_kiosco", id, null);
        return Optional.of(token);
    }

    /** La terminal de ese token, si sigue autorizada. */
    public Optional<Terminal> validar(String token) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return Optional.empty();
        }
        long ahora = reloj.millis();
        Optional<Object[]> fila = base.jdbc().query(
                "SELECT id, nombre, ultimo_uso_ms FROM terminal_kiosco WHERE hash_token = ? AND revocada_ms IS NULL",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3, Long.class)}, Tokens.sha256(token))
                .stream().findFirst();
        fila.filter(f -> f[2] == null || ahora - (Long) f[2] > ACTUALIZAR_USO_CADA_MS)
                .ifPresent(f -> base.jdbc().update("UPDATE terminal_kiosco SET ultimo_uso_ms = ? WHERE id = ?", ahora, f[0]));
        return fila.map(f -> new Terminal((Long) f[0], (String) f[1]));
    }
}
