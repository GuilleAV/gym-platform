package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * La caja de la recepción, por turno de cada persona (ADR-0018 §8): se abre con el efectivo inicial, cada cobro en
 * efectivo queda en el turno abierto de quien cobra, y al cerrar se cuenta la plata y queda la diferencia. Así, si
 * falta plata, se sabe en qué turno.
 */
@Service
public class Caja {

    public record CobroDelTurno(long pagoId, long alumnoId, String alumno, BigDecimal monto, long cobradoMs, boolean anulado) {
    }

    /**
     * @param efectivoCobrado lo cobrado en efectivo en el turno (sin los anulados)
     * @param esperado        inicial + efectivo cobrado: lo que debería haber en la caja
     * @param diferencia      contado − esperado (null mientras está abierta)
     */
    public record Turno(long id, String actor, long abiertaMs, BigDecimal montoInicial, BigDecimal efectivoCobrado,
            BigDecimal esperado, Long cerradaMs, BigDecimal contado, BigDecimal diferencia, List<CobroDelTurno> cobros) {
    }

    private final BaseDelGimnasio base;
    private final Auditoria auditoria;
    private final Clock reloj;

    public Caja(BaseDelGimnasio base, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** El turno abierto de esa persona, si tiene. */
    public Optional<Turno> abiertoDe(String actor) {
        return idAbierto(actor).map(this::turno);
    }

    Optional<Long> idAbierto(String actor) {
        return base.jdbc().queryForList("SELECT id FROM caja_turno WHERE abierta_de = ?", Long.class, actor).stream()
                .findFirst();
    }

    public Resultado abrir(String actor, BigDecimal montoInicial) {
        if (montoInicial == null || montoInicial.signum() < 0 || montoInicial.stripTrailingZeros().scale() > 2
                || montoInicial.compareTo(DatosPrecio.MAXIMO) > 0) {
            return Resultado.invalido("montoInicial: cero o más, con hasta 2 decimales");
        }
        try {
            base.jdbc().update("INSERT INTO caja_turno (actor, abierta_ms, monto_inicial) VALUES (?, ?, ?)", actor,
                    reloj.millis(), montoInicial);
        } catch (DuplicateKeyException yaAbierta) {
            return Resultado.conflicto("ya tenés una caja abierta: cerrala antes de abrir otra");
        }
        long id = idAbierto(actor).orElseThrow();
        auditoria.registrar(actor, "CAJA_ABIERTA", "caja_turno", id, "inicial " + montoInicial.toPlainString());
        return Resultado.ok(id);
    }

    /** Cierra el turno con lo que se contó. La diferencia queda registrada (y auditada). */
    public Resultado cerrar(String actor, BigDecimal contado) {
        if (contado == null || contado.signum() < 0 || contado.stripTrailingZeros().scale() > 2
                || contado.compareTo(DatosPrecio.MAXIMO) > 0) {
            return Resultado.invalido("montoContado: cero o más, con hasta 2 decimales");
        }
        return base.enTransaccion(() -> {
            Optional<Long> id = base.jdbc().queryForList("SELECT id FROM caja_turno WHERE abierta_de = ? FOR UPDATE",
                    Long.class, actor).stream().findFirst();
            if (id.isEmpty()) {
                return Resultado.conflicto("no tenés una caja abierta");
            }
            Turno t = turno(id.get());
            base.jdbc().update("""
                    UPDATE caja_turno SET cerrada_ms = ?, monto_esperado = ?, monto_contado = ? WHERE id = ?""",
                    reloj.millis(), t.esperado(), contado, id.get());
            auditoria.registrar(actor, "CAJA_CERRADA", "caja_turno", id.get(), "esperado " + t.esperado().toPlainString()
                    + ", contado " + contado.toPlainString() + ", diferencia " + contado.subtract(t.esperado()).toPlainString());
            return Resultado.ok(id.get());
        });
    }

    /** Los últimos turnos de todo el personal (para el administrador). */
    public List<Turno> ultimos(int cuantos) {
        return base.jdbc().queryForList("SELECT id FROM caja_turno ORDER BY abierta_ms DESC LIMIT ?", Long.class, cuantos)
                .stream().map(this::turno).toList();
    }

    private Turno turno(long id) {
        List<CobroDelTurno> cobros = base.jdbc().query("""
                SELECT p.id, a.id, CONCAT(a.apellido, ', ', a.nombre), p.monto, p.cobrado_ms, p.anulado_ms IS NOT NULL
                FROM pago p JOIN alumno a ON a.id = p.alumno_id WHERE p.caja_turno_id = ? ORDER BY p.cobrado_ms""",
                (rs, n) -> new CobroDelTurno(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getBigDecimal(4),
                        rs.getLong(5), rs.getBoolean(6)), id);
        BigDecimal efectivo = cobros.stream().filter(c -> !c.anulado()).map(CobroDelTurno::monto)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
        return base.jdbc().query("""
                SELECT actor, abierta_ms, monto_inicial, cerrada_ms, monto_esperado, monto_contado FROM caja_turno WHERE id = ?""",
                (rs, n) -> {
                    BigDecimal inicial = rs.getBigDecimal(3);
                    Long cerrada = rs.getObject(4, Long.class);
                    // Cerrada: el esperado quedó fijo al cerrar. Abierta: se calcula ahora.
                    BigDecimal esperado = cerrada != null ? rs.getBigDecimal(5) : inicial.add(efectivo);
                    BigDecimal contado = rs.getBigDecimal(6);
                    return new Turno(id, rs.getString(1), rs.getLong(2), inicial, efectivo, esperado, cerrada, contado,
                            contado == null ? null : contado.subtract(esperado), cobros);
                }, id).getFirst();
    }
}
