package com.gimnasio.comercial;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Qué plan tiene cada alumno y desde cuándo (ADR-0018 paso 2).
 *
 * <p>Reglas:</p>
 * <ul>
 *   <li>Un solo plan MENSUAL a la vez por alumno (sin superposición de fechas). Para pasar a otro, {@link #cambiarPlan}
 *       cierra el actual el día anterior y abre el nuevo, todo junto.</li>
 *   <li>Los PAQUETES se suman al mensual y vencen solos.</li>
 *   <li>Fechas hacia atrás, como mucho hasta el primero del mes actual (para cargar a quien empezó el lunes y se
 *       anotó hoy, sin reescribir meses ya cerrados).</li>
 *   <li>El plan tiene que estar activo y tener precio en la fecha de inicio.</li>
 *   <li>A un alumno dado de baja no se le asigna nada; al darlo de baja se cierra su mensual
 *       ({@link #terminarPorBaja}).</li>
 * </ul>
 *
 * <p>Toda operación que mira las membresías de un alumno para decidir bloquea antes la fila del alumno
 * ({@code SELECT ... FOR UPDATE}): así dos recepcionistas que le asignan un plan al mismo tiempo no pueden dejarle dos
 * mensuales.</p>
 */
@Service
public class Membresias {

    /** Una membresía tal como se muestra. */
    public record Membresia(long id, long planId, String planNombre, String tipo, Integer clases, LocalDate desde,
            LocalDate vence, LocalDate hasta, Periodo.Estado estado, String motivoFin) {
    }

    private static final String CONSULTA = """
            SELECT m.id, m.plan_id, p.nombre, m.tipo, m.clases, m.desde, m.vence, m.hasta, m.motivo_fin
            FROM membresia m JOIN plan p ON p.id = m.plan_id
            """;

    private final BaseDelGimnasio base;
    private final Planes planes;
    private final Auditoria auditoria;
    private final Cuotas cuotas;
    private final Clock reloj;

    public Membresias(BaseDelGimnasio base, Planes planes, Auditoria auditoria, Cuotas cuotas, Clock reloj) {
        this.base = base;
        this.planes = planes;
        this.auditoria = auditoria;
        this.cuotas = cuotas;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ consultas

    /**
     * Las membresías del alumno: primero las que rigen o están programadas, después la historia.
     *
     * @return vacío si el alumno no existe en este gimnasio
     */
    public Optional<List<Membresia>> deAlumno(long alumnoId) {
        if (estadoAlumno(alumnoId, false).isEmpty()) {
            return Optional.empty();
        }
        LocalDate hoy = hoy();
        List<Membresia> todas = base.jdbc().query(CONSULTA + " WHERE m.alumno_id = ? ORDER BY m.desde DESC, m.id DESC",
                (rs, n) -> membresia(rs, hoy), alumnoId);
        return Optional.of(todas.stream()
                .sorted((a, b) -> Boolean.compare(terminada(a), terminada(b))) // estable: conserva el orden por fecha
                .toList());
    }

    /** Las membresías que rigen ese día. Es la API que va a usar la generación de cuotas (paso 3). */
    public List<Membresia> vigentesEn(long alumnoId, LocalDate fecha) {
        return base.jdbc().query(CONSULTA + " WHERE m.alumno_id = ? AND m.desde <= ?", (rs, n) -> membresia(rs, fecha),
                alumnoId, fecha).stream().filter(m -> m.estado() == Periodo.Estado.VIGENTE).toList();
    }

    // ------------------------------------------------------------------ cambios

    /** Le asigna un plan al alumno desde una fecha (por defecto, hoy). */
    public Resultado asignar(long alumnoId, long planId, LocalDate desde, String actor) {
        LocalDate hoy = hoy();
        LocalDate inicio = desde == null ? hoy : desde;
        return base.enTransaccion(() -> {
            Optional<Resultado> problema = verificarAlumno(alumnoId);
            if (problema.isPresent()) {
                return problema.get();
            }
            Optional<Planes.Resumen> plan = planes.detalle(planId).map(Planes.Detalle::plan);
            Optional<Resultado> invalido = verificarPlanYFecha(plan, planId, inicio, hoy);
            if (invalido.isPresent()) {
                return invalido.get();
            }
            Planes.Resumen p = plan.orElseThrow();
            if (DatosPlan.MENSUAL.equals(p.tipo())) {
                Optional<Membresia> choca = mensualQueSeSuperpone(alumnoId, new Periodo(inicio, null, null), null);
                if (choca.isPresent()) {
                    return Resultado.conflicto("planId: ya tiene el plan mensual \"" + choca.get().planNombre()
                            + "\" en esas fechas; usá \"Cambiar de plan\"");
                }
            }
            return Resultado.ok(insertar(alumnoId, p, inicio, actor));
        });
    }

    /**
     * Pasa al alumno de su plan mensual a otro mensual desde una fecha: el actual termina el día anterior y el nuevo
     * empieza ese día. Todo en una transacción: nunca queda sin plan ni con dos.
     */
    public Resultado cambiarPlan(long alumnoId, long planId, LocalDate desde, String actor) {
        LocalDate hoy = hoy();
        LocalDate inicio = desde == null ? hoy : desde;
        return base.enTransaccion(() -> {
            Optional<Resultado> problema = verificarAlumno(alumnoId);
            if (problema.isPresent()) {
                return problema.get();
            }
            Optional<Planes.Resumen> plan = planes.detalle(planId).map(Planes.Detalle::plan);
            Optional<Resultado> invalido = verificarPlanYFecha(plan, planId, inicio, hoy);
            if (invalido.isPresent()) {
                return invalido.get();
            }
            Planes.Resumen nuevo = plan.orElseThrow();
            if (!DatosPlan.MENSUAL.equals(nuevo.tipo())) {
                return Resultado.invalido("planId: para cambiar de plan, el nuevo tiene que ser mensual (los paquetes se suman)");
            }
            // El mensual que rige el día del cambio (o el abierto que empieza después, si es una corrección).
            Optional<Membresia> actual = mensuales(alumnoId).stream()
                    .filter(m -> periodo(m).rigeEn(inicio) || (m.hasta() == null && m.desde().isAfter(inicio)))
                    .findFirst();
            if (actual.isEmpty()) {
                return Resultado.conflicto("planId: no tiene un plan mensual en esa fecha; asignale uno");
            }
            Membresia m = actual.get();
            if (m.planId() == planId) {
                return Resultado.conflicto("planId: ya tiene ese plan");
            }
            if (!m.desde().isBefore(inicio)) {
                return Resultado.conflicto("desde: el plan actual empieza ese mismo día o después; terminalo y asigná el nuevo");
            }
            Optional<Membresia> otra = mensualQueSeSuperpone(alumnoId, new Periodo(inicio, null, null), m.id());
            if (otra.isPresent()) {
                return Resultado.conflicto("desde: ya tiene otro plan mensual programado después de esa fecha");
            }
            cerrar(m.id(), inicio.minusDays(1), "Cambio a " + nuevo.nombre(), actor);
            long id = insertar(alumnoId, nuevo, inicio, actor);
            auditoria.registrar(actor, "MEMBRESIA_CAMBIO_DE_PLAN", "alumno", alumnoId,
                    m.planNombre() + " → " + nuevo.nombre() + " desde " + inicio);
            return Resultado.ok(id);
        });
    }

    /**
     * Termina una membresía el día indicado (por defecto, hoy). Si todavía no empezó, se anula: se borra, porque
     * nunca rigió ni generó nada.
     */
    public Resultado terminar(long alumnoId, long membresiaId, LocalDate hasta, String motivo, String actor) {
        LocalDate hoy = hoy();
        LocalDate fin = hasta == null ? hoy : hasta;
        String motivoLimpio = motivo == null || motivo.isBlank() ? null : motivo.strip();
        if (motivoLimpio != null && motivoLimpio.length() > 200) {
            return Resultado.invalido("motivo: hasta 200 caracteres");
        }
        return base.enTransaccion(() -> {
            if (estadoAlumno(alumnoId, true).isEmpty()) {
                return Resultado.noExiste();
            }
            // Filtrar por alumno además de por id: una membresía de otro alumno "no existe" por esta ruta (IDOR).
            Optional<Membresia> encontrada = base.jdbc().query(CONSULTA + " WHERE m.id = ? AND m.alumno_id = ?",
                    (rs, n) -> membresia(rs, hoy), membresiaId, alumnoId).stream().findFirst();
            if (encontrada.isEmpty()) {
                return Resultado.noExiste();
            }
            Membresia m = encontrada.get();
            if (m.desde().isAfter(hoy)) {
                base.jdbc().update("DELETE FROM membresia WHERE id = ?", membresiaId);
                auditoria.registrar(actor, "MEMBRESIA_ANULADA", "alumno", alumnoId, m.planNombre() + " desde " + m.desde());
                return Resultado.ok(membresiaId);
            }
            if (m.estado() != Periodo.Estado.VIGENTE || m.hasta() != null) {
                return Resultado.conflicto("ya terminó o tiene fecha de fin");
            }
            if (fin.isBefore(m.desde())) {
                return Resultado.invalido("hasta: no puede ser anterior al inicio (" + m.desde() + ")");
            }
            if (fin.isBefore(Periodo.primeroDelMes(hoy))) {
                return Resultado.invalido("hasta: no puede ser anterior al primero de este mes");
            }
            if (m.vence() != null && fin.isAfter(m.vence())) {
                return Resultado.invalido("hasta: el paquete ya vence el " + m.vence());
            }
            cerrar(membresiaId, fin, motivoLimpio, actor);
            return Resultado.ok(membresiaId);
        });
    }

    /**
     * Al dar de baja a un alumno: su mensual termina hoy y lo programado se anula. Los paquetes ya vendidos no se
     * tocan. Lo llama la baja del alumno, dentro de su misma transacción (con la fila del alumno ya bloqueada).
     */
    public void terminarPorBaja(long alumnoId, String actor) {
        LocalDate hoy = hoy();
        for (Membresia m : mensuales(alumnoId)) {
            if (m.desde().isAfter(hoy)) {
                base.jdbc().update("DELETE FROM membresia WHERE id = ?", m.id());
                auditoria.registrar(actor, "MEMBRESIA_ANULADA", "alumno", alumnoId, m.planNombre() + " (baja del alumno)");
            } else if (m.hasta() == null || m.hasta().isAfter(hoy)) {
                cerrar(m.id(), hoy, "Baja del alumno", actor);
            }
        }
    }

    // ------------------------------------------------------------------ auxiliares

    LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }

    /** El alumno existe y no está dado de baja. Bloquea su fila hasta el final de la transacción. */
    private Optional<Resultado> verificarAlumno(long alumnoId) {
        Optional<String> estado = estadoAlumno(alumnoId, true);
        if (estado.isEmpty()) {
            return Optional.of(Resultado.noExiste());
        }
        if ("INACTIVO".equals(estado.get())) {
            return Optional.of(Resultado.conflicto("el alumno está dado de baja: reactivalo primero"));
        }
        return Optional.empty();
    }

    private Optional<Resultado> verificarPlanYFecha(Optional<Planes.Resumen> plan, long planId, LocalDate inicio,
            LocalDate hoy) {
        if (plan.isEmpty() || !plan.get().activo()) {
            return Optional.of(Resultado.invalido("planId: ese plan no existe o está desactivado"));
        }
        if (inicio.isBefore(Periodo.primeroDelMes(hoy))) {
            return Optional.of(Resultado.invalido("desde: no puede ser anterior al primero de este mes"));
        }
        if (inicio.isAfter(hoy.plusDays(90))) {
            return Optional.of(Resultado.invalido("desde: como mucho 90 días para adelante"));
        }
        if (planes.precioEn(planId, inicio).isEmpty()) {
            return Optional.of(Resultado.conflicto("desde: el plan todavía no tiene precio en esa fecha"));
        }
        return Optional.empty();
    }

    private Optional<String> estadoAlumno(long alumnoId, boolean bloquear) {
        return base.jdbc().query("SELECT estado FROM alumno WHERE id = ?" + (bloquear ? " FOR UPDATE" : ""),
                (rs, n) -> rs.getString(1), alumnoId).stream().findFirst();
    }

    private List<Membresia> mensuales(long alumnoId) {
        LocalDate hoy = hoy();
        return base.jdbc().query(CONSULTA + " WHERE m.alumno_id = ? AND m.tipo = 'MENSUAL' ORDER BY m.desde",
                (rs, n) -> membresia(rs, hoy), alumnoId);
    }

    private Optional<Membresia> mensualQueSeSuperpone(long alumnoId, Periodo periodo, Long salvo) {
        return mensuales(alumnoId).stream()
                .filter(m -> salvo == null || m.id() != salvo)
                .filter(m -> periodo(m).seSuperponeCon(periodo))
                .findFirst();
    }

    private long insertar(long alumnoId, Planes.Resumen plan, LocalDate desde, String actor) {
        boolean paquete = DatosPlan.PAQUETE.equals(plan.tipo());
        LocalDate vence = paquete ? desde.plusDays(plan.vigenciaDias() - 1L) : null;
        try {
            base.jdbc().update("""
                    INSERT INTO membresia (alumno_id, plan_id, tipo, clases, desde, vence, creada_por)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""", alumnoId, plan.id(), plan.tipo(), paquete ? plan.clases() : null,
                    desde, vence, actor);
        } catch (DuplicateKeyException carrera) {
            // El respaldo de la base (un solo mensual abierto) frenó algo que el chequeo no vio.
            throw new IllegalStateException("el alumno ya tiene un plan mensual abierto", carrera);
        }
        long id = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auditoria.registrar(actor, "MEMBRESIA_ASIGNADA", "alumno", alumnoId, plan.nombre() + " desde " + desde);
        // El cargo del paquete, o la cuota del mes si el mensual ya empezó (ADR-0018 §3). Misma transacción.
        cuotas.alAsignar(id, actor);
        return id;
    }

    private void cerrar(long membresiaId, LocalDate hasta, String motivo, String actor) {
        base.jdbc().update("""
                UPDATE membresia SET hasta = ?, motivo_fin = ?, terminada_por = ?, terminada_en = CURRENT_TIMESTAMP(6)
                WHERE id = ?""", hasta, motivo, actor, membresiaId);
        Long alumno = base.jdbc().queryForObject("SELECT alumno_id FROM membresia WHERE id = ?", Long.class, membresiaId);
        auditoria.registrar(actor, "MEMBRESIA_TERMINADA", "alumno", alumno, "membresía " + membresiaId + " hasta " + hasta);
    }

    private static Periodo periodo(Membresia m) {
        return new Periodo(m.desde(), m.vence(), m.hasta());
    }

    private static boolean terminada(Membresia m) {
        return m.estado() == Periodo.Estado.TERMINADA || m.estado() == Periodo.Estado.VENCIDA;
    }

    private static Membresia membresia(ResultSet rs, LocalDate hoy) throws SQLException {
        LocalDate desde = rs.getObject(6, LocalDate.class);
        LocalDate vence = rs.getObject(7, LocalDate.class);
        LocalDate hasta = rs.getObject(8, LocalDate.class);
        return new Membresia(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                rs.getObject(5, Integer.class), desde, vence, hasta, new Periodo(desde, vence, hasta).estadoEn(hoy),
                rs.getString(9));
    }
}
