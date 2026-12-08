package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Bonificación manual para un mes (ADR-0018 §6): "el alumno vino a hablar". La carga el administrador, con motivo
 * obligatorio, y se aplica sola a la cuota mensual de ese mes: al generarse, o enseguida si ya existe y no está pagada.
 */
@Service
public class Bonificaciones {

    public record Bonificacion(long id, String periodo, String tipo, BigDecimal valor, String motivo, String creadaPor,
            boolean aplicada, boolean anulada) {
    }

    public record Pedido(String periodo, String tipo, BigDecimal valor, String motivo) {

        public List<String> errores() {
            List<String> errores = new ArrayList<>();
            if (periodo == null || !periodo.matches("\\d{4}-\\d{2}")) {
                errores.add("periodo: con la forma AAAA-MM");
            } else {
                try {
                    YearMonth.parse(periodo);
                } catch (DateTimeParseException malo) {
                    errores.add("periodo: con la forma AAAA-MM");
                }
            }
            String t = tipo == null ? "" : tipo.strip().toUpperCase(Locale.ROOT);
            if (!t.equals("PORCENTAJE") && !t.equals("MONTO")) {
                errores.add("tipo: PORCENTAJE o MONTO");
            }
            if (valor == null || valor.signum() <= 0) {
                errores.add("valor: mayor que cero");
            } else if (valor.stripTrailingZeros().scale() > 2) {
                errores.add("valor: hasta 2 decimales");
            } else if (t.equals("PORCENTAJE") && valor.compareTo(new BigDecimal("100")) > 0) {
                errores.add("valor: un porcentaje va hasta 100");
            } else if (valor.compareTo(DatosPrecio.MAXIMO) > 0) {
                errores.add("valor: demasiado grande");
            }
            if (motivo == null || motivo.strip().length() < 3) {
                errores.add("motivo: obligatorio");
            } else if (motivo.strip().length() > 200) {
                errores.add("motivo: hasta 200 caracteres");
            }
            return errores;
        }
    }

    private final BaseDelGimnasio base;
    private final Libro libro;
    private final Auditoria auditoria;
    private final Clock reloj;

    public Bonificaciones(BaseDelGimnasio base, Libro libro, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.libro = libro;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    public List<Bonificacion> deAlumno(long alumnoId) {
        return base.jdbc().query("""
                SELECT id, periodo, tipo, valor, motivo, creada_por, aplicada_cuota_id IS NOT NULL, anulada_ms IS NOT NULL
                FROM bonificacion WHERE alumno_id = ? ORDER BY periodo DESC, id DESC""",
                (rs, n) -> new Bonificacion(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                        rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getBoolean(8)), alumnoId);
    }

    /** Carga una bonificación (ya validada) y, si la cuota de ese mes existe y no está pagada, la aplica ya. */
    public Resultado crear(long alumnoId, Pedido p, String actor) {
        String periodoActual = ReglasDeCobro.periodo(hoy());
        if (p.periodo().compareTo(periodoActual) < 0) {
            return Resultado.invalido("periodo: no puede ser un mes que ya pasó");
        }
        String tipo = p.tipo().strip().toUpperCase(Locale.ROOT);
        return base.enTransaccion(() -> {
            if (base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ? FOR UPDATE", Long.class, alumnoId).isEmpty()) {
                return Resultado.noExiste();
            }
            Optional<Object[]> cuota = cuotaMensual(alumnoId, p.periodo());
            if (cuota.isPresent() && libro.saldoDeCuota((Long) cuota.get()[0]).signum() <= 0) {
                return Resultado.conflicto("periodo: la cuota de ese mes ya está pagada");
            }
            base.jdbc().update("""
                    INSERT INTO bonificacion (alumno_id, periodo, tipo, valor, motivo, creada_por) VALUES (?, ?, ?, ?, ?, ?)""",
                    alumnoId, p.periodo(), tipo, p.valor(), p.motivo().strip(), actor);
            long id = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            auditoria.registrar(actor, "BONIFICACION_CARGADA", "alumno", alumnoId,
                    p.periodo() + " " + tipo + " " + p.valor().toPlainString() + ": " + p.motivo().strip());
            cuota.ifPresent(c -> aplicarPendientes(alumnoId, (Long) c[0], p.periodo(), (BigDecimal) c[1], actor));
            return Resultado.ok(id);
        });
    }

    /** Anula una bonificación que todavía no se aplicó. */
    public Resultado anular(long alumnoId, long bonificacionId, String actor) {
        int cambiadas = base.jdbc().update("""
                UPDATE bonificacion SET anulada_ms = ? WHERE id = ? AND alumno_id = ? AND aplicada_cuota_id IS NULL
                AND anulada_ms IS NULL""", reloj.millis(), bonificacionId, alumnoId);
        if (cambiadas == 0) {
            boolean existe = !base.jdbc().queryForList("SELECT id FROM bonificacion WHERE id = ? AND alumno_id = ?",
                    Long.class, bonificacionId, alumnoId).isEmpty();
            return existe ? Resultado.conflicto("ya se aplicó o ya estaba anulada") : Resultado.noExiste();
        }
        auditoria.registrar(actor, "BONIFICACION_ANULADA", "alumno", alumnoId, "bonificación " + bonificacionId);
        return Resultado.ok(bonificacionId);
    }

    /**
     * Aplica a la cuota las bonificaciones pendientes de ese mes. Lo llaman la generación de la cuota y
     * {@link #crear}, dentro de su transacción.
     */
    void aplicarPendientes(long alumnoId, long cuotaId, String periodo, BigDecimal base, String actor) {
        List<Object[]> pendientes = this.base.jdbc().query("""
                SELECT id, tipo, valor, motivo FROM bonificacion
                WHERE alumno_id = ? AND periodo = ? AND aplicada_cuota_id IS NULL AND anulada_ms IS NULL ORDER BY id""",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4)},
                alumnoId, periodo);
        for (Object[] b : pendientes) {
            BigDecimal descuento = ReglasDeCobro.bonificacion(base, libro.saldoDeCuota(cuotaId),
                    ReglasDeCobro.TipoValor.valueOf((String) b[1]), (BigDecimal) b[2]);
            libro.anotar(alumnoId, hoy(), "BONIFICACION_MANUAL", descuento.negate(), cuotaId, null,
                    "Bonificación: " + b[3], "BONIF:" + b[0], actor);
            this.base.jdbc().update("UPDATE bonificacion SET aplicada_cuota_id = ? WHERE id = ?", cuotaId, b[0]);
        }
    }

    /** [id, monto_base] de la cuota mensual de ese mes, si ya se generó. */
    private Optional<Object[]> cuotaMensual(long alumnoId, String periodo) {
        return base.jdbc().query("SELECT id, monto_base FROM cuota WHERE alumno_id = ? AND periodo = ? AND tipo = 'MENSUAL'",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, alumnoId, periodo).stream().findFirst();
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }
}
