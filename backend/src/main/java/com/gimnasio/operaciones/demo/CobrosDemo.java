package com.gimnasio.operaciones.demo;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.comercial.Bonificaciones;
import com.gimnasio.comercial.Caja;
import com.gimnasio.comercial.Cobros;
import com.gimnasio.comercial.DatosPlan;
import com.gimnasio.comercial.DatosPrecio;
import com.gimnasio.comercial.Membresias;
import com.gimnasio.comercial.Planes;
import com.gimnasio.comercial.Resultado;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;

/**
 * El contenido de ejemplo de cobros (perfil demo, ADR-0018): planes con un aumento programado, alumnos con su plan,
 * una deuda vencida del mes pasado con recargo, cobros con distintos medios, la caja de la recepción abierta y una
 * bonificación para el mes que viene. Así se puede mostrar el circuito completo apenas se entra.
 *
 * <p><b>Una sola vez:</b> si el gimnasio ya tiene planes, no toca nada.</p>
 *
 * <p>Usa los servicios públicos del módulo comercial (lo mismo que las pantallas), salvo una cosa que ninguna pantalla
 * hace: dejar una cuota del MES PASADO impaga (para mostrar el recargo y la deuda vencida). Eso va con SQL directo.</p>
 */
@Component
@Order(70) // después del entrenamiento de ejemplo (60), que crea a Valentina y a Carlos
@ConditionalOnProperty(name = "gym.demo.contenido", havingValue = "true")
class CobrosDemo implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(CobrosDemo.class);
    private static final String ACTOR = "demo";

    private final Gimnasios gimnasios;
    private final BaseDelGimnasio base;
    private final Planes planes;
    private final Membresias membresias;
    private final Cobros cobros;
    private final Caja caja;
    private final Bonificaciones bonificaciones;
    private final ServicioUsuarios usuarios;
    private final Clock reloj;

    CobrosDemo(Gimnasios gimnasios, BaseDelGimnasio base, Planes planes, Membresias membresias, Cobros cobros, Caja caja,
            Bonificaciones bonificaciones, ServicioUsuarios usuarios, Clock reloj) {
        this.gimnasios = gimnasios;
        this.base = base;
        this.planes = planes;
        this.membresias = membresias;
        this.cobros = cobros;
        this.caja = caja;
        this.bonificaciones = bonificaciones;
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        for (ContenidoDemo.Perfil perfil : ContenidoDemo.PERFILES) {
            gimnasios.activoPorSlug(perfil.slug()).ifPresent(gimnasio -> {
                try {
                    if (cargar(gimnasio, perfil.slug())) {
                        LOG.info("Cobros de ejemplo listos en {}", perfil.slug());
                    }
                } catch (Exception e) {
                    LOG.warn("No se pudieron cargar los cobros de ejemplo en {}: {}", perfil.slug(), e.toString());
                }
            });
        }
    }

    /** @return true si cargó algo (false: ya tenía planes) */
    boolean cargar(GimnasioActual gimnasio, String slug) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, () -> {
            if (base.jdbc().queryForObject("SELECT COUNT(*) FROM plan", Integer.class) > 0) {
                return false;
            }
            LocalDate hoy = LocalDate.now(reloj.withZone(gimnasio.zonaHoraria()));
            LocalDate primero = hoy.withDayOfMonth(1);

            long libre = plan("Libre", "Musculación y cardio, todos los días", "MENSUAL", null, null, "30000", primero);
            long funcional = plan("Funcional 3 veces por semana", "Clases grupales con profesor", "MENSUAL", null, null,
                    "35000", primero);
            long paquete = plan("Personalizado 8 clases", "Con profesor, para usar en 30 días", "PAQUETE", 8, 30, "48000",
                    primero);
            // Un aumento ya programado para el mes que viene (se ve en "Planes y precios").
            planes.agregarPrecio(libre, new DatosPrecio(new BigDecimal("33000"), primero.plusMonths(1)), ACTOR);

            // Quién cobra en la demo: la recepción si existe; si no, el administrador.
            String cajero = actor("recepcion@" + slug + ".localhost").or(() -> actor("admin@" + slug + ".localhost"))
                    .orElse(ACTOR);
            caja.abrir(cajero, new BigDecimal("10000"));

            // Valentina (la alumna con app): Libre, pagado este mes por transferencia.
            alumnoPorDni(EntrenamientoDemo.DNI_ALUMNA).ifPresent(id -> {
                membresias.asignar(id, libre, primero, ACTOR);
                cobrar(id, "TRANSFERENCIA", "30000", "TRF-" + slug.toUpperCase() + "-0001", null, null, cajero);
            });

            // Carlos (sin app): Funcional desde el mes pasado; debe el mes pasado (vencido, vino después: recargo) y este.
            alumnoPorDni(EntrenamientoDemo.DNI_SIN_APP).ifPresent(id -> {
                membresias.asignar(id, funcional, primero, ACTOR);
                deudaDelMesPasado(id, hoy, "35000", "Funcional 3 veces por semana");
                base.jdbc().update("INSERT INTO asistencia (alumno_id, fecha, entrada_ms, salida_ms, salida_tipo) "
                        + "VALUES (?, ?, ?, ?, 'MANUAL')", id, hoy.minusDays(1), reloj.millis() - 86_400_000L,
                        reloj.millis() - 82_800_000L);
            });

            // Lucía: Libre + paquete personalizado pagado con Mercado Pago; el mes lo debe todavía.
            alumnoPorNombre("Lucía", "Fernández").ifPresent(id -> {
                membresias.asignar(id, libre, primero, ACTOR);
                membresias.asignar(id, paquete, hoy, ACTOR);
                cobrar(id, "MERCADO_PAGO", "48000", "MP-" + slug.toUpperCase() + "-77889", null, null, cajero);
            });

            // Diego: Libre, pagó una parte en efectivo (queda en la caja) y tiene una bonificación para el mes que viene.
            alumnoPorNombre("Diego", "Martínez").ifPresent(id -> {
                membresias.asignar(id, libre, primero, ACTOR);
                cobrar(id, "EFECTIVO", "15000", null, null, null, cajero);
                bonificaciones.crear(id, new Bonificaciones.Pedido(hoy.plusMonths(1).toString().substring(0, 7),
                        "PORCENTAJE", new BigDecimal("50"), "Vino a hablar: viaja la mitad del mes"), ACTOR);
            });
            return true;
        });
    }

    private long plan(String nombre, String descripcion, String tipo, Integer clases, Integer dias, String precio,
            LocalDate desde) {
        Resultado r = planes.crear(new DatosPlan(nombre, descripcion, tipo, clases, dias, new BigDecimal(precio), desde),
                ACTOR);
        if (r.estado() != Resultado.Estado.OK) {
            throw new IllegalStateException("No se pudo crear el plan de ejemplo " + nombre + ": " + r.error());
        }
        return r.id();
    }

    private void cobrar(long alumnoId, String medio, String monto, String referencia, String lote, String cupon,
            String cajero) {
        Resultado r = cobros.cobrar(alumnoId, new Cobros.Pedido(medio, new BigDecimal(monto), referencia, cupon, lote, null,
                UUID.randomUUID().toString()), cajero);
        if (r.estado() != Resultado.Estado.OK) {
            LOG.warn("Cobro de ejemplo no registrado ({}): {}", medio, r.error());
        }
    }

    /** Una cuota del mes pasado, vencida el día 10 e impaga (y la membresía corrida al mes pasado). */
    private void deudaDelMesPasado(long alumnoId, LocalDate hoy, String monto, String plan) {
        LocalDate mesPasado = hoy.minusMonths(1).withDayOfMonth(1);
        long membresia = base.jdbc().queryForObject("SELECT MAX(id) FROM membresia WHERE alumno_id = ?", Long.class,
                alumnoId);
        base.jdbc().update("UPDATE membresia SET desde = ? WHERE id = ?", mesPasado, membresia);
        String periodo = mesPasado.toString().substring(0, 7);
        base.jdbc().update("""
                INSERT INTO cuota (alumno_id, membresia_id, plan_nombre, tipo, periodo, monto_base, vence)
                VALUES (?, ?, ?, 'MENSUAL', ?, ?, ?)""", alumnoId, membresia, plan, periodo, new BigDecimal(monto),
                mesPasado.withDayOfMonth(10));
        long cuota = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        base.jdbc().update("""
                INSERT INTO movimiento_cuenta (alumno_id, fecha, tipo, importe, cuota_id, descripcion, unico, creado_por)
                VALUES (?, ?, 'CARGO_CUOTA', ?, ?, ?, ?, ?)""", alumnoId, mesPasado, new BigDecimal(monto), cuota,
                "Cuota del mes pasado · " + plan, "CARGO:" + cuota, ACTOR);
    }

    private Optional<String> actor(String email) {
        return usuarios.idDe(email).map(Auditoria::usuario);
    }

    private Optional<Long> alumnoPorDni(String dni) {
        return base.jdbc().queryForList("SELECT id FROM alumno WHERE dni = ?", Long.class, dni).stream().findFirst();
    }

    private Optional<Long> alumnoPorNombre(String nombre, String apellido) {
        return base.jdbc().queryForList("SELECT id FROM alumno WHERE nombre = ? AND apellido = ? ORDER BY id LIMIT 1",
                Long.class, nombre, apellido).stream().findFirst();
    }
}
