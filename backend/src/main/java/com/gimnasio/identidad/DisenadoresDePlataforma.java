package com.gimnasio.identidad;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelPanel;

/**
 * Los diseñadores de la plataforma (ADR-0009 §5): cuentas del panel que diseñan la página de los gimnasios que el
 * superadmin les asigna. Viven en el catálogo, como la del superadmin.
 *
 * <p>Se crean por <b>invitación</b>, igual que el personal de un gimnasio: les llega un enlace, eligen su contraseña y
 * nadie más la conoce. Todo corre en el contexto del panel ({@link BaseDelPanel} falla fuera de él).</p>
 */
@Service
public class DisenadoresDePlataforma {

    public static final Duration VIGENCIA = Duration.ofDays(3);

    /** Un diseñador, como lo ve el superadmin. */
    public record Disenador(long id, String email, String nombre, String estado, List<Long> gimnasios) {
        public Disenador {
            gimnasios = List.copyOf(gimnasios);
        }
    }

    /** El correo ya es de una cuenta del panel. */
    public static class CuentaExistente extends RuntimeException {
        CuentaExistente() {
            super("Ese correo ya tiene una cuenta en el panel");
        }
    }

    private final BaseDelPanel base;
    private final PasswordEncoder codificador;
    private final Clock reloj;
    private final SecureRandom azar = new SecureRandom();

    DisenadoresDePlataforma(BaseDelPanel base, PasswordEncoder codificador, Clock reloj) {
        this.base = base;
        this.codificador = codificador;
        this.reloj = reloj;
    }

    public List<Disenador> listar() {
        return base.jdbc().query("""
                SELECT u.id, u.email, u.nombre, u.estado,
                       (SELECT GROUP_CONCAT(a.gimnasio_id ORDER BY a.gimnasio_id) FROM disenador_asignacion a
                         WHERE a.usuario_plataforma_id = u.id) AS gimnasios
                FROM usuario_plataforma u WHERE u.rol = 'DISENADOR' ORDER BY u.nombre, u.id""",
                (fila, n) -> new Disenador(fila.getLong("id"), fila.getString("email"), fila.getString("nombre"),
                        fila.getString("estado"), ids(fila.getString("gimnasios"))));
    }

    /**
     * Crea la cuenta (INVITADO, sin contraseña) y la invitación, en una transacción.
     *
     * @return el token EN CLARO, para el enlace del correo
     * @throws CuentaExistente si el correo ya tiene una cuenta en el panel
     */
    public String invitar(String email, String nombre) {
        String correo = ServicioUsuarios.normalizarEmail(email);
        Integer existentes = base.jdbc().queryForObject("SELECT COUNT(*) FROM usuario_plataforma WHERE email = ?", Integer.class, correo);
        if (existentes != null && existentes > 0) {
            throw new CuentaExistente();
        }
        base.jdbc().update("INSERT INTO usuario_plataforma (email, nombre, rol, estado) VALUES (?, ?, 'DISENADOR', 'INVITADO')",
                correo, nombre.strip());
        long id = base.jdbc().queryForObject("SELECT id FROM usuario_plataforma WHERE email = ?", Long.class, correo);
        return nuevoToken(id);
    }

    /**
     * Reemplaza los gimnasios asignados. Ignora ids repetidos; devuelve false si el diseñador no existe.
     *
     * @throws IllegalArgumentException si algún gimnasio no existe (se controla ANTES de tocar nada)
     */
    public boolean asignar(long disenadorId, List<Long> gimnasios) {
        Integer existe = base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM usuario_plataforma WHERE id = ? AND rol = 'DISENADOR'", Integer.class, disenadorId);
        if (existe == null || existe == 0) {
            return false;
        }
        Set<Long> unicos = new LinkedHashSet<>(gimnasios);
        for (Long gimnasio : unicos) {
            Integer hay = base.jdbc().queryForObject("SELECT COUNT(*) FROM gimnasio WHERE id = ?", Integer.class, gimnasio);
            if (gimnasio == null || hay == null || hay == 0) {
                throw new IllegalArgumentException("gimnasio inexistente");
            }
        }
        base.jdbc().update("DELETE FROM disenador_asignacion WHERE usuario_plataforma_id = ?", disenadorId);
        for (Long gimnasio : unicos) {
            base.jdbc().update("INSERT INTO disenador_asignacion (usuario_plataforma_id, gimnasio_id) VALUES (?, ?)",
                    disenadorId, gimnasio);
        }
        return true;
    }

    /** Los gimnasios asignados a ese correo (vacío si no es diseñador). */
    public List<Long> gimnasiosDe(String email) {
        return base.jdbc().queryForList("""
                SELECT a.gimnasio_id FROM disenador_asignacion a JOIN usuario_plataforma u ON u.id = a.usuario_plataforma_id
                WHERE u.email = ? AND u.rol = 'DISENADOR' AND u.estado = 'ACTIVO' ORDER BY a.gimnasio_id""",
                Long.class, ServicioUsuarios.normalizarEmail(email));
    }

    /** {correo, nombre} de la invitación vigente, sin gastarla; vacío si no existe, venció o ya se usó. */
    public Optional<String[]> abrir(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return base.jdbc().query("""
                SELECT u.email, u.nombre FROM invitacion_plataforma i JOIN usuario_plataforma u ON u.id = i.usuario_plataforma_id
                WHERE i.hash_token = ? AND i.usada_ms IS NULL AND i.expira_ms > ? AND u.estado = 'INVITADO'""",
                (fila, n) -> new String[] {fila.getString(1), fila.getString(2)}, hash(token), reloj.millis()).stream().findFirst();
    }

    /**
     * Guarda la contraseña elegida, activa la cuenta y gasta la invitación. El UPDATE de la invitación es el cerrojo:
     * de dos pedidos simultáneos con el mismo enlace, gana uno solo.
     *
     * @return el correo de la cuenta activada, o vacío si el enlace no sirve
     * @throws IllegalArgumentException si la contraseña no tiene un largo válido (el enlace NO se gasta)
     */
    public Optional<String> aceptar(String token, String clave) {
        if (!Contrasenias.largoValido(clave)) {
            throw new IllegalArgumentException(ServicioUsuarios.mensajeDeLargo());
        }
        Optional<String[]> invitado = abrir(token);
        if (invitado.isEmpty()) {
            return Optional.empty();
        }
        long ahora = reloj.millis();
        int gastadas = base.jdbc().update(
                "UPDATE invitacion_plataforma SET usada_ms = ? WHERE hash_token = ? AND usada_ms IS NULL AND expira_ms > ?",
                ahora, hash(token), ahora);
        if (gastadas != 1) {
            return Optional.empty();
        }
        base.jdbc().update("UPDATE usuario_plataforma SET hash_clave = ?, estado = 'ACTIVO' WHERE email = ? AND estado = 'INVITADO'",
                codificador.encode(clave), invitado.get()[0]);
        return Optional.of(invitado.get()[0]);
    }

    private String nuevoToken(long usuarioId) {
        byte[] bytes = new byte[32];
        azar.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long ahora = reloj.millis();
        base.jdbc().update("""
                INSERT INTO invitacion_plataforma (usuario_plataforma_id, hash_token, creada_ms, expira_ms) VALUES (?, ?, ?, ?)""",
                usuarioId, hash(token), ahora, ahora + VIGENCIA.toMillis());
        return token;
    }

    private static List<Long> ids(String concatenados) {
        if (concatenados == null || concatenados.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(concatenados.split(",")).map(Long::valueOf).toList();
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
