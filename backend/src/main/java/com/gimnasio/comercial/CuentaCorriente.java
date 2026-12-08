package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * La cuenta corriente de un alumno, para verla (ADR-0018 §7): saldo, cuotas con lo que falta pagar (y el recargo si
 * paga hoy), el extracto con saldo acumulado y los cobros. Solo lee: lo que escribe es {@link Libro}.
 */
@Service
public class CuentaCorriente {

    /**
     * @param saldo     lo que falta pagar de la cuota
     * @param recargoHoy el recargo que se sumaría si paga hoy (cero si no corresponde o si ya se fijó)
     * @param estado    PAGADA | PENDIENTE | VENCIDA
     */
    public record CuotaVista(long id, String periodo, String concepto, String tipo, BigDecimal montoBase, LocalDate vence,
            BigDecimal saldo, BigDecimal recargoHoy, BigDecimal aPagarHoy, String estado) {
    }

    /** Un renglón del extracto, como lo espera el dueño del gimnasio: Debe / Haber / Saldo. */
    public record Movimiento(long id, LocalDate fecha, String tipo, String descripcion, BigDecimal debe, BigDecimal haber,
            BigDecimal saldo, Long pagoId) {
    }

    public record Cobro(long id, LocalDate fecha, String medio, BigDecimal monto, String referencia, boolean anulado,
            String registradoPor) {
    }

    /**
     * @param saldo      + debe, − tiene a favor
     * @param aPagarHoy  lo que cancela todo lo pendiente si paga hoy (con recargos)
     * @param saldoAFavor lo que tiene a favor (sin cuota todavía)
     */
    public record Cuenta(BigDecimal saldo, BigDecimal aPagarHoy, BigDecimal saldoAFavor, List<CuotaVista> cuotas,
            List<Movimiento> movimientos, List<Cobro> cobros) {
    }

    private final BaseDelGimnasio base;
    private final Libro libro;
    private final ConfiguracionCobros configuracion;
    private final Clock reloj;

    public CuentaCorriente(BaseDelGimnasio base, Libro libro, ConfiguracionCobros configuracion, Clock reloj) {
        this.base = base;
        this.libro = libro;
        this.configuracion = configuracion;
        this.reloj = reloj;
    }

    /** La cuenta del alumno; vacío si no existe en este gimnasio. */
    public Optional<Cuenta> de(long alumnoId) {
        if (base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ?", Long.class, alumnoId).isEmpty()) {
            return Optional.empty();
        }
        LocalDate hoy = hoy();
        List<ReglasDeCobro.Tramo> tramos = configuracion.parametros().recargoTramos();
        List<CuotaVista> cuotas = base.jdbc().query("""
                SELECT c.id, c.periodo, c.plan_nombre, c.tipo, c.monto_base, c.vence, c.liquidada_ms IS NOT NULL,
                       COALESCE((SELECT SUM(m.importe) FROM movimiento_cuenta m WHERE m.cuota_id = c.id), 0)
                FROM cuota c WHERE c.alumno_id = ? ORDER BY c.vence DESC, c.id DESC LIMIT 36""", (rs, n) -> {
            BigDecimal saldo = rs.getBigDecimal(8);
            String periodo = rs.getString(2);
            LocalDate vence = rs.getObject(6, LocalDate.class);
            BigDecimal recargo = rs.getBoolean(7) ? BigDecimal.ZERO.setScale(2)
                    : ReglasDeCobro.recargo(saldo, periodo, vence, hoy, vinoEntre(alumnoId, vence, hoy), tramos);
            String estado = saldo.signum() <= 0 ? "PAGADA" : vence.isBefore(hoy) ? "VENCIDA" : "PENDIENTE";
            String concepto = "MENSUAL".equals(rs.getString(4))
                    ? "Cuota " + Cuotas.nombreDelMes(periodo) + " · " + rs.getString(3)
                    : "Paquete · " + rs.getString(3);
            return new CuotaVista(rs.getLong(1), periodo, concepto, rs.getString(4), rs.getBigDecimal(5), vence, saldo,
                    recargo, saldo.signum() > 0 ? saldo.add(recargo) : BigDecimal.ZERO.setScale(2), estado);
        }, alumnoId);
        BigDecimal aPagar = cuotas.stream().map(CuotaVista::aPagarHoy).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal aFavor = libro.saldoACuenta(alumnoId).negate().max(BigDecimal.ZERO);
        // El saldo a favor ya descuenta lo que se paga hoy.
        BigDecimal aPagarHoy = aPagar.subtract(aFavor).max(BigDecimal.ZERO).setScale(2);
        List<Movimiento> movimientos = base.jdbc().query("""
                SELECT id, fecha, tipo, descripcion, importe,
                       SUM(importe) OVER (ORDER BY fecha, id) AS acumulado, pago_id
                FROM movimiento_cuenta WHERE alumno_id = ? ORDER BY fecha DESC, id DESC LIMIT 200""", (rs, n) -> {
            BigDecimal importe = rs.getBigDecimal(5);
            return new Movimiento(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4),
                    importe.signum() > 0 ? importe : null, importe.signum() < 0 ? importe.negate() : null,
                    rs.getBigDecimal(6), rs.getObject(7, Long.class));
        }, alumnoId);
        List<Cobro> cobros = base.jdbc().query("""
                SELECT p.id, p.fecha, mp.nombre, p.monto, COALESCE(p.referencia, p.cupon), p.anulado_ms IS NOT NULL,
                       p.registrado_por
                FROM pago p JOIN medio_pago mp ON mp.id = p.medio_pago_id
                WHERE p.alumno_id = ? ORDER BY p.cobrado_ms DESC LIMIT 50""",
                (rs, n) -> new Cobro(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getBigDecimal(4),
                        rs.getString(5), rs.getBoolean(6), rs.getString(7)), alumnoId);
        return Optional.of(new Cuenta(libro.saldo(alumnoId), aPagarHoy, aFavor.setScale(2), cuotas, movimientos, cobros));
    }

    /**
     * ¿Debe alguna cuota vencida hace más de {@code diasTolerancia} días? Es la regla de acceso (ACC-04). Mira el libro,
     * que solo tiene pagos ya registrados: nada "pendiente de confirmar" desbloquea a nadie.
     */
    public boolean debeVencida(long alumnoId, int diasTolerancia) {
        LocalDate limite = hoy().minusDays(diasTolerancia);
        return !base.jdbc().queryForList("""
                SELECT c.id FROM cuota c WHERE c.alumno_id = ? AND c.vence < ?
                AND (SELECT COALESCE(SUM(m.importe), 0) FROM movimiento_cuenta m WHERE m.cuota_id = c.id) > 0 LIMIT 1""",
                Long.class, alumnoId, limite).isEmpty();
    }

    /** ¿Vino al gimnasio después del vencimiento y hasta esa fecha? (condición del recargo, ADR-0018 §5.3) */
    boolean vinoEntre(long alumnoId, LocalDate vence, LocalDate hasta) {
        return !base.jdbc().queryForList(
                "SELECT id FROM asistencia WHERE alumno_id = ? AND fecha > ? AND fecha <= ? LIMIT 1", Long.class,
                alumnoId, vence, hasta).isEmpty();
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }
}
