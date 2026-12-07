package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Los planes del gimnasio actual y su historial de precios (COM-01, COM-02, UC-10, UC-11, ADR-0018).
 *
 * <p>"Hoy" es la fecha local del gimnasio (su zona horaria), no la del servidor: a las 23:30 en Buenos Aires el
 * servidor en UTC ya está en el día siguiente, y un aumento "desde hoy" quedaría mal fechado.</p>
 *
 * <p><b>Umbral de revisión:</b> {@link #listar} trae todos los planes y todos sus precios y arma el historial en Java.
 * Un gimnasio tiene decenas de planes y pocos cambios de precio por año, así que es una consulta chica. Si algún
 * gimnasio pasara de unos 500 planes o 20.000 precios, conviene paginar y calcular el precio vigente en SQL.</p>
 */
@Service
public class Planes {

    /** Cómo terminó una operación. El controlador lo traduce a HTTP. */
    public enum Estado { OK, NO_EXISTE, INVALIDO, CONFLICTO }

    /** @param id el id creado (si corresponde) · @param error el motivo, para INVALIDO y CONFLICTO */
    public record Resultado(Estado estado, Long id, String error) {

        static Resultado ok(Long id) {
            return new Resultado(Estado.OK, id, null);
        }

        static Resultado noExiste() {
            return new Resultado(Estado.NO_EXISTE, null, null);
        }

        static Resultado invalido(String error) {
            return new Resultado(Estado.INVALIDO, null, error);
        }

        static Resultado conflicto(String error) {
            return new Resultado(Estado.CONFLICTO, null, error);
        }
    }

    /**
     * Lo que se ve en la lista de planes.
     *
     * @param precioActual   el que rige hoy; null si el plan todavía no empezó a regir
     * @param proximoPrecio  un aumento programado, si hay
     */
    public record Resumen(long id, String nombre, String descripcion, String tipo, Integer clases, Integer vigenciaDias,
            boolean activo, BigDecimal precioActual, Precio proximoPrecio) {
    }

    /** Un precio del historial. {@code cancelable}: todavía no rige, así que se puede cancelar. */
    public record Precio(long id, BigDecimal precio, LocalDate vigenteDesde, boolean vigente, boolean cancelable) {
    }

    /** Un plan con su historial completo, del más nuevo al más viejo. */
    public record Detalle(Resumen plan, List<Precio> precios) {
    }

    private final BaseDelGimnasio base;
    private final Auditoria auditoria;
    private final Clock reloj;

    public Planes(BaseDelGimnasio base, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    // ------------------------------------------------------------------ consultas

    /** Los planes por nombre, con el precio de hoy y el próximo aumento. */
    public List<Resumen> listar(boolean incluirInactivos) {
        LocalDate hoy = hoy();
        Map<Long, Fila> filas = new LinkedHashMap<>();
        base.jdbc().query("SELECT id, nombre, descripcion, tipo, clases, vigencia_dias, activo FROM plan"
                + (incluirInactivos ? "" : " WHERE activo") + " ORDER BY activo DESC, nombre",
                (ResultSet rs) -> {
                    Fila f = fila(rs);
                    filas.put(f.id(), f);
                });
        Map<Long, List<HistorialDePrecios.Tramo>> tramos = new LinkedHashMap<>();
        base.jdbc().query("SELECT plan_id, id, precio, vigente_desde FROM plan_precio", (ResultSet rs) -> {
            tramos.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(tramo(rs, 2));
        });
        return filas.values().stream()
                .map(f -> resumen(f, new HistorialDePrecios(tramos.getOrDefault(f.id(), List.of())), hoy))
                .toList();
    }

    /** Un plan con todo su historial de precios. Vacío si no existe en este gimnasio. */
    public Optional<Detalle> detalle(long planId) {
        LocalDate hoy = hoy();
        return buscar(planId).map(f -> {
            HistorialDePrecios historial = historial(planId);
            Long vigente = historial.vigenteEn(hoy).map(HistorialDePrecios.Tramo::id).orElse(null);
            List<Precio> precios = historial.tramos().reversed().stream()
                    .map(t -> new Precio(t.id(), t.precio(), t.vigenteDesde(), Long.valueOf(t.id()).equals(vigente),
                            !HistorialDePrecios.yaRige(t, hoy)))
                    .toList();
            return new Detalle(resumen(f, historial, hoy), precios);
        });
    }

    /**
     * El precio de un plan en una fecha. Es la API que van a usar las cuotas y los paquetes (ADR-0018 §2): el
     * monto de cada cargo sale de acá y se copia en el cargo, para que un aumento posterior no lo cambie.
     */
    public Optional<BigDecimal> precioEn(long planId, LocalDate fecha) {
        return historial(planId).precioEn(fecha);
    }

    // ------------------------------------------------------------------ cambios

    /** Crea el plan con su primer precio, todo junto o nada. */
    public Resultado crear(DatosPlan datos, String actor) {
        LocalDate desde = datos.vigenteDesde() == null ? hoy() : datos.vigenteDesde();
        if (desde.isBefore(hoy())) {
            return Resultado.invalido("vigenteDesde: no puede ser anterior a hoy");
        }
        String tipo = datos.tipoNormalizado();
        try {
            long id = base.enTransaccion(() -> {
                base.jdbc().update("INSERT INTO plan (nombre, descripcion, tipo, clases, vigencia_dias) VALUES (?, ?, ?, ?, ?)",
                        datos.nombre().strip(), DatosPlan.limpio(datos.descripcion()), tipo, datos.clases(), datos.vigenciaDias());
                long nuevo = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                insertarPrecio(nuevo, datos.precio(), desde, actor);
                auditoria.registrar(actor, "PLAN_CREADO", "plan", nuevo, tipo + " " + datos.precio().toPlainString()
                        + " desde " + desde);
                return nuevo;
            });
            return Resultado.ok(id);
        } catch (DuplicateKeyException repetido) {
            return Resultado.conflicto("nombre: ya hay un plan activo con ese nombre");
        }
    }

    /** Cambia nombre y descripción. El tipo, las clases y la vigencia no se tocan (RN-06). */
    public Resultado editarTextos(long planId, DatosPlan.Textos textos, String actor) {
        if (buscar(planId).isEmpty()) {
            return Resultado.noExiste();
        }
        try {
            base.jdbc().update("UPDATE plan SET nombre = ?, descripcion = ? WHERE id = ?",
                    textos.nombre().strip(), DatosPlan.limpio(textos.descripcion()), planId);
        } catch (DuplicateKeyException repetido) {
            return Resultado.conflicto("nombre: ya hay un plan activo con ese nombre");
        }
        auditoria.registrar(actor, "PLAN_EDITADO", "plan", planId, null);
        return Resultado.ok(planId);
    }

    /** Activa o desactiva. Un plan desactivado deja de ofrecerse, pero lo ya vendido sigue igual. */
    public Resultado cambiarActivo(long planId, boolean activo, String actor) {
        if (buscar(planId).isEmpty()) {
            return Resultado.noExiste();
        }
        try {
            base.jdbc().update("UPDATE plan SET activo = ? WHERE id = ?", activo, planId);
        } catch (DuplicateKeyException repetido) {
            // Reactivar uno que se llama igual que otro activo.
            return Resultado.conflicto("nombre: ya hay un plan activo con ese nombre; cambiale el nombre a uno de los dos");
        }
        auditoria.registrar(actor, activo ? "PLAN_ACTIVADO" : "PLAN_DESACTIVADO", "plan", planId, null);
        return Resultado.ok(planId);
    }

    /** Programa un precio nuevo (un aumento) desde una fecha que no puede ser anterior a hoy (COM-02). */
    public Resultado agregarPrecio(long planId, DatosPrecio datos, String actor) {
        if (buscar(planId).isEmpty()) {
            return Resultado.noExiste();
        }
        if (datos.vigenteDesde().isBefore(hoy())) {
            return Resultado.invalido("vigenteDesde: no puede ser anterior a hoy (los aumentos no son retroactivos)");
        }
        try {
            long id = base.enTransaccion(() -> {
                long nuevo = insertarPrecio(planId, datos.precio(), datos.vigenteDesde(), actor);
                auditoria.registrar(actor, "PLAN_PRECIO_PROGRAMADO", "plan", planId,
                        datos.precio().toPlainString() + " desde " + datos.vigenteDesde());
                return nuevo;
            });
            return Resultado.ok(id);
        } catch (DuplicateKeyException repetido) {
            return Resultado.conflicto("vigenteDesde: ya hay un precio que empieza ese día; cancelalo primero");
        }
    }

    /**
     * Cancela un precio que todavía no empezó a regir. Uno que ya rige es historia y no se toca. Tampoco se puede
     * dejar un plan sin ningún precio.
     */
    public Resultado cancelarPrecio(long planId, long precioId, String actor) {
        LocalDate hoy = hoy();
        return base.enTransaccion(() -> {
            // FOR UPDATE: bloquea los precios del plan mientras se decide, así dos cancelaciones al mismo tiempo no
            // pueden dejar el plan sin precio.
            List<HistorialDePrecios.Tramo> tramos = base.jdbc().query(
                    "SELECT id, precio, vigente_desde FROM plan_precio WHERE plan_id = ? FOR UPDATE",
                    (rs, n) -> tramo(rs, 1), planId);
            Optional<HistorialDePrecios.Tramo> tramo = tramos.stream().filter(t -> t.id() == precioId).findFirst();
            if (tramo.isEmpty()) {
                return Resultado.noExiste();
            }
            if (HistorialDePrecios.yaRige(tramo.get(), hoy)) {
                return Resultado.conflicto("ese precio ya rige: no se puede cancelar (para cambiarlo, programá uno nuevo)");
            }
            if (tramos.size() == 1) {
                return Resultado.conflicto("es el único precio del plan: programá otro antes de cancelarlo");
            }
            base.jdbc().update("DELETE FROM plan_precio WHERE id = ?", precioId);
            auditoria.registrar(actor, "PLAN_PRECIO_CANCELADO", "plan", planId,
                    tramo.get().precio().toPlainString() + " desde " + tramo.get().vigenteDesde());
            return Resultado.ok(precioId);
        });
    }

    // ------------------------------------------------------------------ auxiliares

    /** La fecha de hoy en la zona horaria del gimnasio actual. */
    LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }

    private long insertarPrecio(long planId, BigDecimal precio, LocalDate desde, String actor) {
        base.jdbc().update("INSERT INTO plan_precio (plan_id, precio, vigente_desde, creado_por) VALUES (?, ?, ?, ?)",
                planId, precio, desde, actor);
        return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private HistorialDePrecios historial(long planId) {
        return new HistorialDePrecios(base.jdbc().query(
                "SELECT id, precio, vigente_desde FROM plan_precio WHERE plan_id = ?", (rs, n) -> tramo(rs, 1), planId));
    }

    private Optional<Fila> buscar(long planId) {
        return base.jdbc().query("SELECT id, nombre, descripcion, tipo, clases, vigencia_dias, activo FROM plan WHERE id = ?",
                (rs, n) -> fila(rs), planId).stream().findFirst();
    }

    private static Resumen resumen(Fila f, HistorialDePrecios historial, LocalDate hoy) {
        Precio proximo = historial.proximoDespuesDe(hoy)
                .map(t -> new Precio(t.id(), t.precio(), t.vigenteDesde(), false, true)).orElse(null);
        return new Resumen(f.id(), f.nombre(), f.descripcion(), f.tipo(), f.clases(), f.vigenciaDias(), f.activo(),
                historial.precioEn(hoy).orElse(null), proximo);
    }

    private record Fila(long id, String nombre, String descripcion, String tipo, Integer clases, Integer vigenciaDias,
            boolean activo) {
    }

    private static Fila fila(ResultSet rs) throws SQLException {
        return new Fila(rs.getLong("id"), rs.getString("nombre"), rs.getString("descripcion"), rs.getString("tipo"),
                rs.getObject("clases", Integer.class), rs.getObject("vigencia_dias", Integer.class), rs.getBoolean("activo"));
    }

    private static HistorialDePrecios.Tramo tramo(ResultSet rs, int desde) throws SQLException {
        return new HistorialDePrecios.Tramo(rs.getLong(desde), rs.getBigDecimal(desde + 1),
                rs.getObject(desde + 2, LocalDate.class));
    }
}
