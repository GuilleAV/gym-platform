package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * El libro de la cuenta corriente (ADR-0018 §7). Es el ÚNICO lugar que escribe en {@code movimiento_cuenta}, y solo
 * inserta: nunca hay UPDATE ni DELETE. Un error se corrige con un movimiento inverso.
 *
 * <p>Se usa siempre dentro de la transacción del hecho que origina el movimiento (generar una cuota, cobrar, anular):
 * o se guardan los dos, o ninguno (RN-11).</p>
 */
@Component
class Libro {

    private final BaseDelGimnasio base;

    Libro(BaseDelGimnasio base) {
        this.base = base;
    }

    /**
     * Anota un movimiento.
     *
     * @param importe + aumenta la deuda, − la reduce. Cero no se anota.
     * @param unico   clave para los movimientos que pueden existir una sola vez ('RECARGO:12'), o null
     * @return false si ya existía uno con esa clave única (no se anota de nuevo: idempotente)
     */
    boolean anotar(long alumnoId, LocalDate fecha, String tipo, BigDecimal importe, Long cuotaId, Long pagoId,
            String descripcion, String unico, String actor) {
        if (importe.signum() == 0) {
            return false;
        }
        try {
            base.jdbc().update("""
                    INSERT INTO movimiento_cuenta (alumno_id, fecha, tipo, importe, cuota_id, pago_id, descripcion, unico,
                        creado_por) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    alumnoId, fecha, tipo, importe, cuotaId, pagoId, recortar(descripcion), unico, actor);
            return true;
        } catch (DuplicateKeyException yaEstaba) {
            return false;
        }
    }

    /** Lo que falta pagar de una cuota (negativo no debería pasar: los pagos se imputan hasta cubrir el saldo). */
    BigDecimal saldoDeCuota(long cuotaId) {
        return base.jdbc().queryForObject(
                "SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE cuota_id = ?", BigDecimal.class, cuotaId);
    }

    /** Lo que está "a cuenta" (sin cuota): negativo = saldo a favor del alumno. */
    BigDecimal saldoACuenta(long alumnoId) {
        return base.jdbc().queryForObject(
                "SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE alumno_id = ? AND cuota_id IS NULL",
                BigDecimal.class, alumnoId);
    }

    /** El saldo total del alumno: + debe, − tiene a favor. */
    BigDecimal saldo(long alumnoId) {
        return base.jdbc().queryForObject(
                "SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE alumno_id = ?", BigDecimal.class, alumnoId);
    }

    /**
     * Si el alumno tiene saldo a favor, lo usa para pagar esta cuota (dos movimientos que suman cero: sale de "a
     * cuenta" y entra en la cuota).
     */
    void aplicarSaldoAFavor(long alumnoId, long cuotaId, LocalDate fecha, String actor) {
        BigDecimal aFavor = saldoACuenta(alumnoId).negate();
        BigDecimal saldo = saldoDeCuota(cuotaId);
        if (aFavor.signum() <= 0 || saldo.signum() <= 0) {
            return;
        }
        BigDecimal aplicar = aFavor.min(saldo);
        anotar(alumnoId, fecha, "APLICACION_SALDO", aplicar, null, null, "Saldo a favor usado", null, actor);
        anotar(alumnoId, fecha, "APLICACION_SALDO", aplicar.negate(), cuotaId, null, "Pagado con saldo a favor", null, actor);
    }

    private static String recortar(String texto) {
        return texto.length() <= 200 ? texto : texto.substring(0, 200);
    }
}
