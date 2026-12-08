package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Cobrar y anular cobros (ADR-0018 §5, §8 y §9). Todos los medios se registran a mano: la recepción carga el pago
 * cuando ya vio que la plata llegó (no hay estados pendientes).
 *
 * <p>Al cobrar, el monto se imputa a las cuotas impagas de la más vieja a la más nueva. A cada cuota que recibe su
 * primer pago se le fija el recargo por pago fuera de término (si corresponde): desde ahí no se recalcula. Lo que
 * sobra queda como saldo a favor y se usa solo en la próxima cuota.</p>
 *
 * <p>Idempotente: cada cobro trae una clave generada por la pantalla. Si llega dos veces (doble clic, wifi lento), se
 * registra uno solo.</p>
 */
@Service
public class Cobros {

    public record Medio(long id, String codigo, String nombre, boolean esEfectivo, boolean pideReferencia,
            boolean pideCupon, boolean pideCuotas, BigDecimal recargoPorcentaje, boolean activo) {
    }

    public record Pedido(String medio, BigDecimal monto, String referencia, String cupon, String lote, Integer cuotasTarjeta,
            String claveIdempotencia) {
    }

    public record Linea(String descripcion, BigDecimal importe) {
    }

    /**
     * @param montoAplicado lo que se descontó de la deuda
     * @param recargoMedio  lo que se cobró de más por el medio (ej. crédito)
     * @param total         lo que se recibió
     * @param lineas        el desglose: recargos fijados y cuánto fue a cada cuota
     */
    public record Recibo(long pagoId, LocalDate fecha, String alumno, String medio, String comprobante,
            BigDecimal montoAplicado, BigDecimal recargoMedio, BigDecimal total, List<Linea> lineas, BigDecimal saldoDespues,
            boolean anulado, String registradoPor) {
    }

    private static final String UUID = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    private final BaseDelGimnasio base;
    private final Libro libro;
    private final Caja caja;
    private final CuentaCorriente cuentas;
    private final ConfiguracionCobros configuracion;
    private final Auditoria auditoria;
    private final Clock reloj;

    public Cobros(BaseDelGimnasio base, Libro libro, Caja caja, CuentaCorriente cuentas, ConfiguracionCobros configuracion,
            Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.libro = libro;
        this.caja = caja;
        this.cuentas = cuentas;
        this.configuracion = configuracion;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ medios

    public List<Medio> medios() {
        return base.jdbc().query("""
                SELECT id, codigo, nombre, es_efectivo, pide_referencia, pide_cupon, pide_cuotas, recargo_porcentaje, activo
                FROM medio_pago ORDER BY orden, id""",
                (rs, n) -> new Medio(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBoolean(5),
                        rs.getBoolean(6), rs.getBoolean(7), rs.getBigDecimal(8), rs.getBoolean(9)));
    }

    /** Activa o desactiva un medio, o cambia su recargo (ej. 10 % por crédito). */
    public Resultado configurarMedio(long medioId, Boolean activo, BigDecimal recargo, String actor) {
        if (recargo != null && (recargo.signum() < 0 || recargo.compareTo(new BigDecimal("100")) > 0
                || recargo.stripTrailingZeros().scale() > 2)) {
            return Resultado.invalido("recargoPorcentaje: de 0 a 100, con hasta 2 decimales");
        }
        int cambiadas = base.jdbc().update("""
                UPDATE medio_pago SET activo = COALESCE(?, activo), recargo_porcentaje = COALESCE(?, recargo_porcentaje)
                WHERE id = ?""", activo, recargo, medioId);
        if (cambiadas == 0) {
            return Resultado.noExiste();
        }
        auditoria.registrar(actor, "MEDIO_DE_PAGO_CONFIGURADO", "medio_pago", medioId,
                "activo " + activo + ", recargo " + (recargo == null ? "-" : recargo.toPlainString()));
        return Resultado.ok(medioId);
    }

    // ------------------------------------------------------------------ cobrar

    /** Errores de formato del pedido (los que no necesitan la base). */
    public static List<String> errores(Pedido p) {
        List<String> errores = new ArrayList<>();
        if (p.medio() == null || p.medio().isBlank()) {
            errores.add("medio: obligatorio");
        }
        DatosPrecio.validarPrecio(errores, p.monto());
        errores.replaceAll(e -> e.replace("precio:", "monto:"));
        if (p.claveIdempotencia() == null || !p.claveIdempotencia().matches(UUID)) {
            errores.add("claveIdempotencia: obligatoria (UUID)");
        }
        largo(errores, "referencia", p.referencia(), 60);
        largo(errores, "cupon", p.cupon(), 20);
        largo(errores, "lote", p.lote(), 20);
        if (p.cuotasTarjeta() != null && (p.cuotasTarjeta() < 1 || p.cuotasTarjeta() > 24)) {
            errores.add("cuotasTarjeta: de 1 a 24");
        }
        return errores;
    }

    /** Registra un cobro (ya validado con {@link #errores}). */
    public Resultado cobrar(long alumnoId, Pedido p, String actor) {
        Optional<Medio> medio = medios().stream()
                .filter(m -> m.codigo().equalsIgnoreCase(p.medio().strip()) && m.activo()).findFirst();
        if (medio.isEmpty()) {
            return Resultado.invalido("medio: no existe o no está habilitado");
        }
        Medio m = medio.get();
        String referencia = limpio(p.referencia());
        String cupon = limpio(p.cupon());
        String lote = limpio(p.lote());
        if (m.pideReferencia() && referencia == null) {
            return Resultado.invalido("referencia: poné el número de operación");
        }
        if (m.pideCupon() && (cupon == null || lote == null)) {
            return Resultado.invalido("cupon: poné el cupón y el lote del posnet");
        }
        Integer cuotasTarjeta = m.pideCuotas() ? (p.cuotasTarjeta() == null ? 1 : p.cuotasTarjeta()) : null;
        LocalDate hoy = hoy();
        try {
            return base.enTransaccion(() -> {
                if (base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ? FOR UPDATE", Long.class, alumnoId).isEmpty()) {
                    return Resultado.noExiste();
                }
                Optional<Object[]> repetido = base.jdbc().query("SELECT id, alumno_id FROM pago WHERE clave_idempotencia = ?",
                        (rs, n) -> new Object[] {rs.getLong(1), rs.getLong(2)}, p.claveIdempotencia()).stream().findFirst();
                if (repetido.isPresent()) {
                    // El mismo cobro llegó dos veces: se devuelve el primero, sin registrar otro.
                    return (Long) repetido.get()[1] == alumnoId ? Resultado.ok((Long) repetido.get()[0])
                            : Resultado.conflicto("claveIdempotencia: ya se usó en otro cobro");
                }
                Long turno = null;
                if (m.esEfectivo()) {
                    Optional<Long> abierto = caja.idAbierto(actor);
                    if (abierto.isEmpty()) {
                        return Resultado.conflicto("medio: abrí tu caja antes de cobrar en efectivo");
                    }
                    turno = abierto.get();
                }
                BigDecimal recargoMedio = ReglasDeCobro.recargoDelMedio(p.monto(), m.recargoPorcentaje());
                BigDecimal total = p.monto().add(recargoMedio);
                base.jdbc().update("""
                        INSERT INTO pago (alumno_id, medio_pago_id, monto, recargo_medio, fecha, cobrado_ms, referencia, cupon,
                            lote, cuotas_tarjeta, caja_turno_id, clave_idempotencia, registrado_por)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", alumnoId, m.id(), total, recargoMedio, hoy,
                        reloj.millis(), referencia, cupon, lote, cuotasTarjeta, turno, p.claveIdempotencia(), actor);
                long pagoId = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                if (recargoMedio.signum() > 0) {
                    String texto = "Recargo por pagar con " + m.nombre().toLowerCase(Locale.ROOT) + " ("
                            + m.recargoPorcentaje().stripTrailingZeros().toPlainString() + " %)";
                    libro.anotar(alumnoId, hoy, "RECARGO_MEDIO", recargoMedio, null, pagoId, texto, null, actor);
                    libro.anotar(alumnoId, hoy, "PAGO", recargoMedio.negate(), null, pagoId, texto + " pagado", null, actor);
                }
                imputar(alumnoId, pagoId, p.monto(), m.nombre(), hoy, actor);
                auditoria.registrar(actor, "PAGO_REGISTRADO", "alumno", alumnoId,
                        "pago " + pagoId + ": " + total.toPlainString() + " en " + m.codigo());
                return Resultado.ok(pagoId);
            });
        } catch (DuplicateKeyException repetido) {
            // Dos cobros iguales al mismo tiempo, o el mismo comprobante cargado dos veces.
            return Resultado.conflicto(referencia != null || cupon != null
                    ? "referencia: ese comprobante ya se cargó en otro cobro"
                    : "claveIdempotencia: ese cobro ya se está registrando");
        }
    }

    /** Anula un cobro: movimientos inversos en la cuenta (nada se borra), con motivo y usuario. Solo el administrador. */
    public Resultado anular(long alumnoId, long pagoId, String motivo, String actor) {
        if (motivo == null || motivo.strip().length() < 3) {
            return Resultado.invalido("motivo: obligatorio");
        }
        if (motivo.strip().length() > 200) {
            return Resultado.invalido("motivo: hasta 200 caracteres");
        }
        LocalDate hoy = hoy();
        return base.enTransaccion(() -> {
            base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ? FOR UPDATE", Long.class, alumnoId);
            Optional<Boolean> anulado = base.jdbc().query(
                    "SELECT anulado_ms IS NOT NULL FROM pago WHERE id = ? AND alumno_id = ? FOR UPDATE",
                    (rs, n) -> rs.getBoolean(1), pagoId, alumnoId).stream().findFirst();
            if (anulado.isEmpty()) {
                return Resultado.noExiste();
            }
            if (anulado.get()) {
                return Resultado.conflicto("ese cobro ya estaba anulado");
            }
            // Se revierte lo que movió el pago (no los recargos de mora que fijó: esos son deuda del alumno).
            List<Object[]> movimientos = base.jdbc().query("""
                    SELECT importe, cuota_id, descripcion FROM movimiento_cuenta
                    WHERE pago_id = ? AND tipo IN ('PAGO', 'PAGO_A_CUENTA', 'RECARGO_MEDIO')""",
                    (rs, n) -> new Object[] {rs.getBigDecimal(1), rs.getObject(2, Long.class), rs.getString(3)}, pagoId);
            for (Object[] mov : movimientos) {
                libro.anotar(alumnoId, hoy, "ANULACION_PAGO", ((BigDecimal) mov[0]).negate(), (Long) mov[1], pagoId,
                        "Anulado: " + mov[2], null, actor);
            }
            base.jdbc().update("UPDATE pago SET anulado_ms = ?, anulado_por = ?, motivo_anulacion = ? WHERE id = ?",
                    reloj.millis(), actor, motivo.strip(), pagoId);
            auditoria.registrar(actor, "PAGO_ANULADO", "alumno", alumnoId, "pago " + pagoId + ": " + motivo.strip());
            return Resultado.ok(pagoId);
        });
    }

    /** El recibo de un cobro (desglose incluido). Vacío si no es de ese alumno. */
    public Optional<Recibo> recibo(long alumnoId, long pagoId) {
        return base.jdbc().query("""
                SELECT p.id, p.fecha, CONCAT(a.nombre, ' ', a.apellido), mp.nombre,
                       COALESCE(p.referencia, CONCAT('Lote ', p.lote, ' · cupón ', p.cupon)), p.monto, p.recargo_medio,
                       p.anulado_ms IS NOT NULL, p.registrado_por
                FROM pago p JOIN alumno a ON a.id = p.alumno_id JOIN medio_pago mp ON mp.id = p.medio_pago_id
                WHERE p.id = ? AND p.alumno_id = ?""", (rs, n) -> {
            List<Linea> lineas = base.jdbc().query("""
                    SELECT descripcion, importe FROM movimiento_cuenta
                    WHERE pago_id = ? AND tipo IN ('RECARGO_MORA', 'RECARGO_MEDIO', 'PAGO', 'PAGO_A_CUENTA') ORDER BY id""",
                    (r, i) -> new Linea(r.getString(1), r.getBigDecimal(2)), pagoId);
            BigDecimal total = rs.getBigDecimal(6);
            BigDecimal recargoMedio = rs.getBigDecimal(7);
            return new Recibo(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4),
                    rs.getString(5), total.subtract(recargoMedio), recargoMedio, total, lineas, libro.saldo(alumnoId),
                    rs.getBoolean(8), rs.getString(9));
        }, pagoId, alumnoId).stream().findFirst();
    }

    // ------------------------------------------------------------------ auxiliares

    /** Reparte el monto entre las cuotas impagas, de la más vieja a la más nueva; lo que sobra queda a favor. */
    private void imputar(long alumnoId, long pagoId, BigDecimal monto, String medio, LocalDate hoy, String actor) {
        List<ReglasDeCobro.Tramo> tramos = configuracion.parametros().recargoTramos();
        List<Object[]> impagas = base.jdbc().query("""
                SELECT c.id, c.periodo, c.vence, c.liquidada_ms IS NOT NULL, c.tipo, c.plan_nombre FROM cuota c
                WHERE c.alumno_id = ?
                AND (SELECT COALESCE(SUM(m.importe), 0) FROM movimiento_cuenta m WHERE m.cuota_id = c.id) > 0
                ORDER BY c.vence, c.id""",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getBoolean(4),
                        rs.getString(5), rs.getString(6)}, alumnoId);
        BigDecimal resto = monto;
        for (Object[] c : impagas) {
            if (resto.signum() <= 0) {
                break;
            }
            long cuotaId = (Long) c[0];
            String periodo = (String) c[1];
            LocalDate vence = (LocalDate) c[2];
            String concepto = "MENSUAL".equals(c[4]) ? "Cuota " + Cuotas.nombreDelMes(periodo) + " · " + c[5]
                    : "Paquete · " + c[5];
            if (!(Boolean) c[3]) {
                // Primer pago de esta cuota: se fija el recargo de hoy y no se vuelve a calcular.
                BigDecimal recargo = ReglasDeCobro.recargo(libro.saldoDeCuota(cuotaId), periodo, vence, hoy,
                        cuentas.vinoEntre(alumnoId, vence, hoy), tramos);
                libro.anotar(alumnoId, hoy, "RECARGO_MORA", recargo, cuotaId, pagoId,
                        "Recargo por pago fuera de término · " + concepto, "RECARGO:" + cuotaId, actor);
                base.jdbc().update("UPDATE cuota SET liquidada_ms = ? WHERE id = ?", reloj.millis(), cuotaId);
            }
            BigDecimal aplicar = resto.min(libro.saldoDeCuota(cuotaId));
            libro.anotar(alumnoId, hoy, "PAGO", aplicar.negate(), cuotaId, pagoId, "Pago en " + medio.toLowerCase(Locale.ROOT)
                    + " · " + concepto, null, actor);
            resto = resto.subtract(aplicar);
        }
        if (resto.signum() > 0) {
            libro.anotar(alumnoId, hoy, "PAGO_A_CUENTA", resto.negate(), null, pagoId, "Queda a favor", null, actor);
        }
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }

    private static void largo(List<String> errores, String campo, String valor, int maximo) {
        if (valor != null && valor.strip().length() > maximo) {
            errores.add(campo + ": hasta " + maximo + " caracteres");
        }
    }

    private static String limpio(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }
}
