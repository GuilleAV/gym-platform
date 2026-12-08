package com.gimnasio.kiosco;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * "Entré", el tablero de presentes y la salida (ACC-01, ACC-02, ADR-0016 §3 y §4).
 *
 * <p>Quien entró hace más de {@link #PRESENTE_HASTA} deja de figurar como presente. Esa salida es <b>estimada</b>
 * (AUTOMATICA) y se guarda distinta de la que marca el alumno (MANUAL): RN-08 prohíbe presentarla como comprobada.</p>
 */
@Service
public class Asistencias {

    public static final Duration PRESENTE_HASTA = Duration.ofHours(4);

    /** Una tarjeta del tablero. {@code id} es el de la asistencia (no el del alumno). Sin alias, no se muestra. */
    public record Tarjeta(long id, String alias, long desdeMs) {
    }

    /** @param presentes cuántos hay, se vean o no en el tablero */
    public record Tablero(int presentes, List<Tarjeta> tarjetas) {
    }

    private final BaseDelGimnasio base;
    private final Clock reloj;

    public Asistencias(BaseDelGimnasio base, Clock reloj) {
        this.base = base;
        this.reloj = reloj;
    }

    /**
     * Registra la entrada. Si ya entró y sigue presente, no hace nada (tocar dos veces no duplica). Si quedó una
     * abierta vieja (se fue sin marcar), se cierra como AUTOMATICA y se abre la nueva.
     *
     * @param terminalId la tablet, o null si la cargó la recepción a mano
     */
    public void entrar(long alumnoId, Long terminalId) {
        long ahora = reloj.millis();
        base.enTransaccion(() -> {
            base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ? FOR UPDATE", Long.class, alumnoId);
            cerrarViejas(alumnoId, ahora);
            boolean presente = !base.jdbc().queryForList(
                    "SELECT id FROM asistencia WHERE alumno_id = ? AND salida_ms IS NULL", Long.class, alumnoId).isEmpty();
            if (!presente) {
                try {
                    base.jdbc().update("INSERT INTO asistencia (alumno_id, fecha, entrada_ms, terminal_id) VALUES (?, ?, ?, ?)",
                            alumnoId, hoy(), ahora, terminalId);
                } catch (DuplicateKeyException alMismoTiempo) {
                    // Otro pedido simultáneo ya la abrió (la base lo garantiza): queda una sola.
                }
            }
            return null;
        });
    }

    /** El alumno marca que se va: salida comprobada. */
    public boolean salir(long alumnoId) {
        return base.jdbc().update("""
                UPDATE asistencia SET salida_ms = ?, salida_tipo = 'MANUAL' WHERE alumno_id = ? AND salida_ms IS NULL""",
                reloj.millis(), alumnoId) > 0;
    }

    public Tablero tablero() {
        long desde = reloj.millis() - PRESENTE_HASTA.toMillis();
        List<Object[]> filas = base.jdbc().query("""
                SELECT a.id, CASE WHEN k.visible THEN k.alias END, a.entrada_ms
                FROM asistencia a LEFT JOIN alumno_kiosco k ON k.alumno_id = a.alumno_id
                WHERE a.salida_ms IS NULL AND a.entrada_ms > ? ORDER BY a.entrada_ms DESC""",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getLong(3)}, desde);
        List<Tarjeta> tarjetas = filas.stream().filter(f -> f[1] != null)
                .map(f -> new Tarjeta((Long) f[0], (String) f[1], (Long) f[2])).toList();
        return new Tablero(filas.size(), tarjetas);
    }

    /** El alumno de una tarjeta del tablero, si sigue presente y se muestra. */
    public Optional<Long> alumnoDeTarjeta(long asistenciaId) {
        return base.jdbc().queryForList("""
                SELECT a.alumno_id FROM asistencia a JOIN alumno_kiosco k ON k.alumno_id = a.alumno_id AND k.visible
                WHERE a.id = ? AND a.salida_ms IS NULL AND a.entrada_ms > ?""", Long.class, asistenciaId,
                reloj.millis() - PRESENTE_HASTA.toMillis()).stream().findFirst();
    }

    private void cerrarViejas(long alumnoId, long ahora) {
        base.jdbc().update("""
                UPDATE asistencia SET salida_ms = entrada_ms + ?, salida_tipo = 'AUTOMATICA'
                WHERE alumno_id = ? AND salida_ms IS NULL AND entrada_ms <= ?""",
                PRESENTE_HASTA.toMillis(), alumnoId, ahora - PRESENTE_HASTA.toMillis());
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }
}
