package com.gimnasio.kiosco;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * El PIN del kiosco, el alias y el consentimiento para aparecer en el tablero (ADR-0016 §2 y §4).
 *
 * <p>Un PIN de 6 dígitos tiene un millón de combinaciones: solo sirve si no se pueden probar muchas. Por eso:</p>
 * <ul>
 *   <li><b>Por alumno:</b> 5 fallos → 1 minuto; cada fallo más duplica el bloqueo, hasta 1 hora.</li>
 *   <li><b>Por tablet:</b> 20 fallos en 10 minutos → la tablet no acepta PINs por 10 minutos (frena a quien prueba
 *       "123123" con muchos alumnos, que el límite por alumno no ve).</li>
 *   <li>Se guarda con Argon2 (como las contraseñas): quien robe la base no lo lee.</li>
 * </ul>
 */
@Service
public class PinesDeKiosco {

    static final int FALLOS_ALUMNO = 5;
    static final Duration BLOQUEO_ALUMNO_INICIAL = Duration.ofMinutes(1);
    static final Duration BLOQUEO_ALUMNO_MAXIMO = Duration.ofHours(1);
    static final int FALLOS_TERMINAL = 20;
    static final Duration VENTANA_TERMINAL = Duration.ofMinutes(10);
    static final Duration BLOQUEO_TERMINAL = Duration.ofMinutes(10);
    /** Pasado este tiempo sin fallar, el contador del alumno vuelve a cero. */
    private static final Duration OLVIDO_ALUMNO = Duration.ofHours(1);

    private static final Pattern SEIS_DIGITOS = Pattern.compile("^[0-9]{6}$");
    private static final Pattern ALIAS = Pattern.compile("^[\\p{L}0-9 .'-]{2,20}$");

    public record MiKiosco(boolean tienePin, String alias, boolean visible, String aliasSugerido) {
    }

    public sealed interface Verificacion {
        record Correcto() implements Verificacion {
        }

        record Incorrecto() implements Verificacion {
        }

        record Bloqueado(long segundos) implements Verificacion {
        }
    }

    private final BaseDelGimnasio base;
    private final PasswordEncoder codificador;
    private final Auditoria auditoria;
    private final Clock reloj;
    /** Para tardar lo mismo cuando el alumno no tiene PIN: si no, el tiempo de respuesta delataría quién tiene. */
    private final String hashDeRelleno;

    public PinesDeKiosco(BaseDelGimnasio base, PasswordEncoder codificador, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.codificador = codificador;
        this.auditoria = auditoria;
        this.reloj = reloj;
        this.hashDeRelleno = codificador.encode("000000-relleno");
    }

    /** Errores del PIN: 6 dígitos y que no sea de los que se adivinan primero. */
    public static List<String> errores(String pin) {
        List<String> errores = new ArrayList<>();
        if (pin == null || !SEIS_DIGITOS.matcher(pin).matches()) {
            errores.add("pin: tienen que ser 6 números");
        } else if (esFacil(pin)) {
            errores.add("pin: es muy fácil de adivinar (números repetidos o seguidos)");
        }
        return errores;
    }

    static boolean esFacil(String pin) {
        boolean todosIguales = pin.chars().distinct().count() == 1;
        boolean subiendo = true;
        boolean bajando = true;
        for (int i = 1; i < pin.length(); i++) {
            int diferencia = pin.charAt(i) - pin.charAt(i - 1);
            subiendo &= diferencia == 1;
            bajando &= diferencia == -1;
        }
        // "121212", "123123": dos o tres dígitos que se repiten.
        boolean patron = pin.substring(0, 2).repeat(3).equals(pin) || pin.substring(0, 3).repeat(2).equals(pin);
        return todosIguales || subiendo || bajando || patron;
    }

    public static List<String> erroresDeAlias(String alias) {
        return alias == null || !ALIAS.matcher(alias.strip()).matches()
                ? List.of("alias: de 2 a 20 letras, números, espacios o puntos")
                : List.of();
    }

    public MiKiosco de(long alumnoId) {
        String sugerido = base.jdbc().queryForObject(
                "SELECT CONCAT(nombre, ' ', LEFT(apellido, 1), '.') FROM alumno WHERE id = ?", String.class, alumnoId);
        return base.jdbc().query("SELECT hash_pin IS NOT NULL, alias, visible FROM alumno_kiosco WHERE alumno_id = ?",
                (rs, n) -> new MiKiosco(rs.getBoolean(1), rs.getString(2), rs.getBoolean(3), sugerido), alumnoId)
                .stream().findFirst().orElse(new MiKiosco(false, null, false, sugerido));
    }

    /** Guarda el PIN (ya validado con {@link #errores}). Lo pone el alumno o, en el mostrador, la recepción. */
    public void guardarPin(long alumnoId, String pin, String actor) {
        base.jdbc().update("""
                INSERT INTO alumno_kiosco (alumno_id, hash_pin) VALUES (?, ?) AS nuevo
                ON DUPLICATE KEY UPDATE hash_pin = nuevo.hash_pin""", alumnoId, codificador.encode(pin));
        base.jdbc().update("DELETE FROM intento_pin WHERE tipo = 'ALUMNO' AND clave = ?", alumnoId);
        auditoria.registrar(actor, "PIN_KIOSCO_CAMBIADO", "alumno", alumnoId, null);
    }

    /** Alias y consentimiento para aparecer en el tablero. Solo lo decide el alumno. */
    public void configurar(long alumnoId, String alias, boolean visible) {
        base.jdbc().update("""
                INSERT INTO alumno_kiosco (alumno_id, alias, visible) VALUES (?, ?, ?) AS nuevo
                ON DUPLICATE KEY UPDATE alias = nuevo.alias, visible = nuevo.visible""", alumnoId, alias.strip(), visible);
    }

    /**
     * Verifica el PIN de un alumno en una tablet, respetando los bloqueos. {@code alumnoId} vacío (DNI que no existe)
     * cuenta como fallo de la tablet y tarda lo mismo que un PIN equivocado.
     */
    public Verificacion verificar(Optional<Long> alumnoId, long terminalId, String pin) {
        long ahora = reloj.millis();
        long bloqueo = Math.max(bloqueadoHasta("TERMINAL", terminalId), alumnoId.map(id -> bloqueadoHasta("ALUMNO", id)).orElse(0L));
        if (bloqueo > ahora) {
            return new Verificacion.Bloqueado(Math.max(1, (bloqueo - ahora + 999) / 1000));
        }
        String hash = alumnoId.flatMap(id -> base.jdbc().queryForList(
                "SELECT hash_pin FROM alumno_kiosco WHERE alumno_id = ? AND hash_pin IS NOT NULL", String.class, id)
                .stream().findFirst()).orElse(null);
        boolean correcto = pin != null && pin.length() <= 20 && codificador.matches(pin, hash == null ? hashDeRelleno : hash)
                && hash != null;
        if (correcto) {
            base.jdbc().update("DELETE FROM intento_pin WHERE tipo = 'ALUMNO' AND clave = ?", alumnoId.get());
            return new Verificacion.Correcto();
        }
        sumarFallo("TERMINAL", terminalId, ahora);
        alumnoId.ifPresent(id -> sumarFallo("ALUMNO", id, ahora));
        return new Verificacion.Incorrecto();
    }

    private long bloqueadoHasta(String tipo, long clave) {
        return base.jdbc().queryForList("SELECT bloqueado_hasta_ms FROM intento_pin WHERE tipo = ? AND clave = ?", Long.class,
                tipo, clave).stream().findFirst().orElse(0L);
    }

    private void sumarFallo(String tipo, long clave, long ahora) {
        long olvido = "ALUMNO".equals(tipo) ? OLVIDO_ALUMNO.toMillis() : VENTANA_TERMINAL.toMillis();
        // Atómico: dos fallos simultáneos no se pierden (como intento_ingreso, V3).
        base.jdbc().update("""
                INSERT INTO intento_pin (tipo, clave, fallos, ultimo_fallo_ms) VALUES (?, ?, 1, ?) AS nuevo
                ON DUPLICATE KEY UPDATE
                    fallos = IF(intento_pin.ultimo_fallo_ms < ?, 1, intento_pin.fallos + 1),
                    ultimo_fallo_ms = nuevo.ultimo_fallo_ms""", tipo, clave, ahora, ahora - olvido);
        int fallos = base.jdbc().queryForObject("SELECT fallos FROM intento_pin WHERE tipo = ? AND clave = ?", Integer.class,
                tipo, clave);
        long bloqueo = "ALUMNO".equals(tipo) ? bloqueoAlumno(fallos) : (fallos >= FALLOS_TERMINAL ? BLOQUEO_TERMINAL.toMillis() : 0);
        if (bloqueo > 0) {
            base.jdbc().update("UPDATE intento_pin SET bloqueado_hasta_ms = ? WHERE tipo = ? AND clave = ?", ahora + bloqueo,
                    tipo, clave);
        }
    }

    /** 5 fallos → 1 minuto, 6 → 2, 7 → 4… hasta 1 hora. */
    static long bloqueoAlumno(int fallos) {
        if (fallos < FALLOS_ALUMNO) {
            return 0;
        }
        long minutos = 1L << Math.min(fallos - FALLOS_ALUMNO, 10);
        return Math.min(BLOQUEO_ALUMNO_INICIAL.toMillis() * minutos, BLOQUEO_ALUMNO_MAXIMO.toMillis());
    }
}
