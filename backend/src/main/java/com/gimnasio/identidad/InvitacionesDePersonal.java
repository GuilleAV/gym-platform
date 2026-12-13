package com.gimnasio.identidad;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.notificaciones.Correo;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Invitar a alguien del personal (paso 2B, y paso 3): recibe un enlace por correo y elige su contraseña.
 *
 * <p><b>Por qué una invitación y no una contraseña inicial:</b> si el sistema (o quien invita) inventara la
 * contraseña y la mandara por correo, esa contraseña quedaría escrita en un mail para siempre y alguien más la
 * conocería. Con la invitación, solo la persona invitada la elige y nadie más la ve.</p>
 *
 * <p>El token es aleatorio (32 bytes: imposible de adivinar), de un solo uso, vence a los {@link #VIGENCIA 3 días}
 * y en la base se guarda solo su SHA-256. Todo corre en el gimnasio del contexto: una invitación de un gimnasio
 * no existe en la base de otro.</p>
 */
@Service
public class InvitacionesDePersonal {

    /** Más corta que la del alumno (7 días): estas cuentas pueden más. Se reenvía si vence. */
    public static final Duration VIGENCIA = Duration.ofDays(3);
    private static final int BYTES_TOKEN = 32;

    /** La persona invitada, para mostrarle "Hola, X" antes de que elija su contraseña. */
    public record Invitado(long usuarioId, String email, String nombre) {
    }

    /** El correo ya tiene una cuenta activa (o de alumno) en este gimnasio: no se la puede "re-invitar". */
    public static class CuentaExistente extends RuntimeException {
        CuentaExistente() {
            super("El correo ya tiene una cuenta en este gimnasio");
        }
    }

    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final Clock reloj;
    private final SecureRandom azar = new SecureRandom();

    InvitacionesDePersonal(BaseDelGimnasio base, ServicioUsuarios usuarios, Clock reloj) {
        this.base = base;
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    /**
     * Crea la cuenta (estado INVITADO, sin contraseña), le asigna el rol y genera la invitación, todo en una
     * transacción. Si la persona ya estaba invitada y no aceptó, anula la invitación anterior y crea otra (reenvío).
     *
     * @return el token EN CLARO, para armar el enlace del correo (no se guarda en ningún lado)
     * @throws CuentaExistente si el correo ya tiene una cuenta que no es una invitación de personal pendiente
     */
    public String invitar(String email, String nombre, String rol) {
        return base.enTransaccion(() -> {
            String correo = ServicioUsuarios.normalizarEmail(email);
            long usuarioId = usuarios.idDe(correo).map(id -> {
                if (!esInvitacionPendiente(id)) {
                    throw new CuentaExistente();
                }
                return id;
            }).orElseGet(() -> usuarios.crearInvitado(correo, nombre));
            usuarios.asignarRol(correo, rol); // idempotente
            return nuevoToken(usuarioId);
        });
    }

    /** La invitación vigente de ese token, o vacío si no existe, venció o ya se usó. No la gasta. */
    public Optional<Invitado> abrir(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return base.jdbc().query("""
                SELECT u.id, u.email, u.nombre FROM invitacion_personal i JOIN usuario u ON u.id = i.usuario_id
                WHERE i.hash_token = ? AND i.usada_ms IS NULL AND i.expira_ms > ? AND u.estado = 'INVITADO'
                """, (fila, n) -> new Invitado(fila.getLong(1), fila.getString(2), fila.getString(3)),
                hash(token), reloj.millis()).stream().findFirst();
    }

    /**
     * Acepta la invitación: guarda la contraseña elegida, activa la cuenta y gasta el token, en una transacción.
     * El {@code FOR UPDATE} bloquea la fila: si llegan dos "aceptar" a la vez con el mismo token, solo uno gana.
     *
     * @return el correo de la cuenta activada, o vacío si el token no es válido (no existe, venció o ya se usó)
     * @throws IllegalArgumentException si la contraseña no tiene un largo válido (el token NO se gasta)
     */
    public Optional<String> aceptar(String token, String clave) {
        if (!Contrasenias.largoValido(clave)) {
            throw new IllegalArgumentException(ServicioUsuarios.mensajeDeLargo());
        }
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return base.enTransaccion(() -> {
            long ahora = reloj.millis();
            List<Long> ids = base.jdbc().queryForList("""
                    SELECT i.id FROM invitacion_personal i JOIN usuario u ON u.id = i.usuario_id
                    WHERE i.hash_token = ? AND i.usada_ms IS NULL AND i.expira_ms > ? AND u.estado = 'INVITADO'
                    FOR UPDATE
                    """, Long.class, hash(token), ahora);
            if (ids.isEmpty()) {
                return Optional.<String>empty();
            }
            long usuarioId = base.jdbc().queryForObject("SELECT usuario_id FROM invitacion_personal WHERE id = ?",
                    Long.class, ids.getFirst());
            usuarios.cambiarClave(usuarioId, clave);
            base.jdbc().update("UPDATE usuario SET estado = 'ACTIVO' WHERE id = ? AND estado = 'INVITADO'", usuarioId);
            base.jdbc().update("UPDATE invitacion_personal SET usada_ms = ? WHERE id = ?", ahora, ids.getFirst());
            return usuarios.emailDe(usuarioId);
        });
    }

    /**
     * Genera una invitación nueva para alguien que ya estaba invitado y todavía no aceptó (reenvío). Anula la anterior.
     *
     * @return el token EN CLARO, o vacío si esa cuenta no tiene una invitación de personal pendiente
     */
    public Optional<String> reinvitar(long usuarioId) {
        return base.enTransaccion(() -> esInvitacionPendiente(usuarioId) ? Optional.of(nuevoToken(usuarioId)) : Optional.empty());
    }

    /** Cuándo se generó la última invitación de esa cuenta (para no reenviar más de una por minuto). */
    public Optional<Long> ultimaInvitacionMs(long usuarioId) {
        return Optional.ofNullable(base.jdbc().queryForObject(
                "SELECT MAX(creada_ms) FROM invitacion_personal WHERE usuario_id = ?", Long.class, usuarioId));
    }

    /**
     * El correo de la invitación. {@code enlace} ya trae el token en el fragmento ({@code #t=}).
     *
     * @param rol el nombre visible del rol (ej. "Recepción / caja"), para que sepa a qué lo invitan
     */
    public static Correo correo(String para, String nombre, String gimnasio, String rol, String enlace) {
        String texto = """
                Hola %s,

                Te invitaron a sumarte a %s como "%s". Para activar tu cuenta, entrá a este enlace y elegí tu contraseña:

                %s

                El enlace vence en %d días y sirve una sola vez. Después entrás con este correo y esa contraseña.

                Si no esperabas este mensaje, ignoralo.
                """.formatted(nombre, gimnasio, rol, enlace, VIGENCIA.toDays());
        return new Correo(para, "Activá tu cuenta en " + gimnasio, texto, gimnasio);
    }

    private boolean esInvitacionPendiente(long usuarioId) {
        Integer pendientes = base.jdbc().queryForObject("""
                SELECT COUNT(*) FROM usuario u JOIN invitacion_personal i ON i.usuario_id = u.id
                WHERE u.id = ? AND u.estado = 'INVITADO'
                """, Integer.class, usuarioId);
        return pendientes != null && pendientes > 0;
    }

    private String nuevoToken(long usuarioId) {
        byte[] bytes = new byte[BYTES_TOKEN];
        azar.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long ahora = reloj.millis();
        base.jdbc().update("UPDATE invitacion_personal SET usada_ms = ? WHERE usuario_id = ? AND usada_ms IS NULL", ahora,
                usuarioId);
        base.jdbc().update("INSERT INTO invitacion_personal (usuario_id, hash_token, creada_ms, expira_ms) VALUES (?, ?, ?, ?)",
                usuarioId, hash(token), ahora, ahora + VIGENCIA.toMillis());
        return token;
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
