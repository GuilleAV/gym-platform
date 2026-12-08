package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * La generación de cuotas (ADR-0018 §3).
 *
 * <ul>
 *   <li><b>Mensual:</b> desde el día de generación (por defecto el 1), una cuota por mes para cada membresía mensual
 *       que rige en el mes, con el precio vigente del plan (que se COPIA en la cuota). La corre un job todas las
 *       madrugadas: si el servidor estuvo apagado el día 1, al día siguiente genera las que faltan. Una membresía que
 *       se asigna en el mes genera su cuota en el momento.</li>
 *   <li><b>Paquete:</b> un solo cargo, al venderlo (o el día que empieza, si se vendió con fecha futura).</li>
 * </ul>
 *
 * <p><b>Idempotente por la base:</b> {@code UNIQUE (membresia_id, periodo)} y una sola cuota mensual por alumno y mes.
 * Correr la generación veinte veces deja las mismas cuotas.</p>
 *
 * <p><b>Umbral de revisión:</b> genera de a una membresía por transacción, en el hilo del job. Para miles de alumnos
 * por gimnasio sigue bien (es una vez por día y por mes); si un gimnasio pasara de unos 20.000 alumnos activos,
 * conviene procesar por lotes.</p>
 */
@Service
public class Cuotas {

    private static final Logger LOG = LoggerFactory.getLogger(Cuotas.class);
    private static final String SISTEMA = "sistema";

    private record MembresiaParaCuota(long id, long alumnoId, long planId, String planNombre, String tipo,
            LocalDate desde) {
    }

    private final BaseDelGimnasio base;
    private final Planes planes;
    private final ConfiguracionCobros configuracion;
    private final Libro libro;
    private final Bonificaciones bonificaciones;
    private final Clock reloj;

    public Cuotas(BaseDelGimnasio base, Planes planes, ConfiguracionCobros configuracion, Libro libro,
            Bonificaciones bonificaciones, Clock reloj) {
        this.base = base;
        this.planes = planes;
        this.configuracion = configuracion;
        this.libro = libro;
        this.bonificaciones = bonificaciones;
        this.reloj = reloj;
    }

    /**
     * Genera las cuotas mensuales del mes de hoy que falten, en el gimnasio actual.
     *
     * @return cuántas cuotas nuevas se crearon
     */
    public int generarDelMes() {
        LocalDate hoy = hoy();
        ConfiguracionCobros.Parametros p = configuracion.parametros();
        if (hoy.getDayOfMonth() < p.diaGeneracion()) {
            return 0;
        }
        LocalDate primero = hoy.withDayOfMonth(1);
        List<MembresiaParaCuota> candidatas = base.jdbc().query("""
                SELECT m.id, m.alumno_id, m.plan_id, pl.nombre, m.tipo, m.desde
                FROM membresia m JOIN plan pl ON pl.id = m.plan_id JOIN alumno a ON a.id = m.alumno_id
                WHERE m.tipo = 'MENSUAL' AND m.desde <= ? AND (m.hasta IS NULL OR m.hasta >= ?) AND a.estado <> 'INACTIVO'
                ORDER BY m.id""", (rs, n) -> fila(rs), hoy, primero);
        // Paquetes que empezaron y todavía no tienen su cargo (los que se vendieron con fecha futura).
        List<MembresiaParaCuota> paquetes = base.jdbc().query("""
                SELECT m.id, m.alumno_id, m.plan_id, pl.nombre, m.tipo, m.desde
                FROM membresia m JOIN plan pl ON pl.id = m.plan_id
                WHERE m.tipo = 'PAQUETE' AND m.desde <= ? AND NOT EXISTS (SELECT 1 FROM cuota c WHERE c.membresia_id = m.id)
                ORDER BY m.id""", (rs, n) -> fila(rs), hoy);
        int creadas = 0;
        for (MembresiaParaCuota m : paquetes) {
            try {
                if (base.enTransaccion(() -> crearPaquete(m, SISTEMA))) {
                    creadas++;
                }
            } catch (RuntimeException e) {
                LOG.warn("No se pudo generar el cargo del paquete {}: {}", m.id(), e.getClass().getSimpleName());
            }
        }
        for (MembresiaParaCuota m : candidatas) {
            try {
                if (base.enTransaccion(() -> crearMensual(m, hoy, p, SISTEMA))) {
                    creadas++;
                }
            } catch (RuntimeException e) {
                // Una membresía con un problema no frena al resto. Sin datos personales en el log.
                LOG.warn("No se pudo generar la cuota de la membresía {}: {}", m.id(), e.getClass().getSimpleName());
            }
        }
        return creadas;
    }

    /**
     * La cuota de una membresía recién asignada: el cargo del paquete, o la cuota mensual del mes si ya empezó y ya
     * pasó el día de generación. Lo llama {@link Membresias} dentro de su transacción.
     */
    void alAsignar(long membresiaId, String actor) {
        LocalDate hoy = hoy();
        MembresiaParaCuota m = base.jdbc().query("""
                SELECT m.id, m.alumno_id, m.plan_id, pl.nombre, m.tipo, m.desde
                FROM membresia m JOIN plan pl ON pl.id = m.plan_id WHERE m.id = ?""", (rs, n) -> fila(rs), membresiaId)
                .getFirst();
        if (m.desde().isAfter(hoy)) {
            return; // programada: la genera el job cuando empiece (y si se anula antes, no deja nada)
        }
        if (DatosPlan.PAQUETE.equals(m.tipo())) {
            crearPaquete(m, actor);
            return;
        }
        ConfiguracionCobros.Parametros p = configuracion.parametros();
        if (hoy.getDayOfMonth() >= p.diaGeneracion()) {
            crearMensual(m, hoy, p, actor);
        }
    }

    // ------------------------------------------------------------------ auxiliares

    /** @return true si creó la cuota; false si ya existía o no corresponde */
    private boolean crearMensual(MembresiaParaCuota m, LocalDate hoy, ConfiguracionCobros.Parametros p, String actor) {
        String periodo = ReglasDeCobro.periodo(hoy);
        // Bloquear al alumno: dos generaciones al mismo tiempo (job + asignación) no se pisan.
        base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ? FOR UPDATE", Long.class, m.alumnoId());
        boolean yaTiene = !base.jdbc().queryForList(
                "SELECT id FROM cuota WHERE alumno_id = ? AND periodo = ? AND tipo = 'MENSUAL'", Long.class,
                m.alumnoId(), periodo).isEmpty();
        if (yaTiene) {
            return false; // ej. cambió de plan a mitad de mes: el mes ya está cobrado con el plan anterior
        }
        LocalDate desdeDelPrecio = m.desde().isAfter(hoy.withDayOfMonth(1)) ? m.desde() : hoy.withDayOfMonth(1);
        Optional<BigDecimal> precio = planes.precioEn(m.planId(), desdeDelPrecio);
        if (precio.isEmpty()) {
            LOG.warn("El plan {} no tiene precio para {}: no se generó la cuota de la membresía {}", m.planId(), periodo,
                    m.id());
            return false;
        }
        LocalDate vencimiento = ReglasDeCobro.vencimiento(periodo, p.diaVencimiento());
        // Quien empieza después del vencimiento tiene hasta hoy: no nace con la cuota vencida.
        LocalDate vence = vencimiento.isBefore(hoy) ? hoy : vencimiento;
        Optional<Long> cuota = insertar(m, periodo, precio.get(), vence);
        if (cuota.isEmpty()) {
            return false;
        }
        long id = cuota.get();
        libro.anotar(m.alumnoId(), hoy, "CARGO_CUOTA", precio.get(), id, null,
                "Cuota " + nombreDelMes(periodo) + " · " + m.planNombre(), "CARGO:" + id, actor);
        if (ReglasDeCobro.esIngresoTardio(esPrimeraMembresia(m), m.desde(), periodo, p.diaCorteIngresoTardio())) {
            libro.anotar(m.alumnoId(), hoy, "BONIFICACION_INGRESO_TARDIO", precio.get().negate(), id, null,
                    "Ingreso después del día " + p.diaCorteIngresoTardio() + ": empieza a pagar el mes que viene",
                    "TARDIO:" + id, actor);
        }
        bonificaciones.aplicarPendientes(m.alumnoId(), id, periodo, precio.get(), actor);
        libro.aplicarSaldoAFavor(m.alumnoId(), id, hoy, actor);
        return true;
    }

    /** @return true si creó el cargo */
    private boolean crearPaquete(MembresiaParaCuota m, String actor) {
        String periodo = ReglasDeCobro.periodo(m.desde());
        BigDecimal precio = planes.precioEn(m.planId(), m.desde()).orElseThrow(); // Membresias ya lo verificó
        LocalDate hoy = hoy();
        Optional<Long> cuota = insertar(m, periodo, precio, hoy); // se paga al comprarlo
        cuota.ifPresent(id -> {
            libro.anotar(m.alumnoId(), hoy, "CARGO_CUOTA", precio, id, null, "Paquete · " + m.planNombre(), "CARGO:" + id,
                    actor);
            libro.aplicarSaldoAFavor(m.alumnoId(), id, hoy, actor);
        });
        return cuota.isPresent();
    }

    private Optional<Long> insertar(MembresiaParaCuota m, String periodo, BigDecimal monto, LocalDate vence) {
        try {
            base.jdbc().update("""
                    INSERT INTO cuota (alumno_id, membresia_id, plan_nombre, tipo, periodo, monto_base, vence)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""", m.alumnoId(), m.id(), m.planNombre(), m.tipo(), periodo, monto, vence);
        } catch (DuplicateKeyException yaExiste) {
            return Optional.empty();
        }
        return Optional.of(base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class));
    }

    private boolean esPrimeraMembresia(MembresiaParaCuota m) {
        Long primera = base.jdbc().queryForObject("SELECT MIN(id) FROM membresia WHERE alumno_id = ?", Long.class,
                m.alumnoId());
        return primera != null && primera == m.id();
    }

    /** '2026-12' → 'diciembre 2026'. */
    static String nombreDelMes(String periodo) {
        YearMonth mes = YearMonth.parse(periodo);
        return mes.getMonth().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.of("es", "AR")) + " "
                + mes.getYear();
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }

    private static MembresiaParaCuota fila(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new MembresiaParaCuota(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getString(5),
                rs.getObject(6, LocalDate.class));
    }
}
