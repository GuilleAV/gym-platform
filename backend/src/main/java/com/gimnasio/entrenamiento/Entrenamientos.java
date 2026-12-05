package com.gimnasio.entrenamiento;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Lo que hace el alumno (ADR-0012 §4, RUT-03): sesiones de entrenamiento y series realizadas, y su progreso.
 *
 * <p>Todos los métodos reciben el {@code alumnoId} ya resuelto por quien llama (la sesión del alumno en la app, o el
 * PIN en el kiosco de F1-8) y filtran siempre por él: un id de sesión de otro alumno da "no encontrada" (IDOR).
 *
 * <p>Lo realizado vive en tablas propias (RN-07): nada de acá modifica la rutina indicada.
 */
@Service
public class Entrenamientos {

    public static final int MAXIMO_SERIES = 20;

    public record SerieHecha(long rutinaEjercicioId, int numero, Integer repeticiones, Integer segundos, BigDecimal peso) {
    }

    /**
     * @param plan       el día tal como lo indicó el profesor en esa versión
     * @param laVezPasada por ejercicio del catálogo, las series de la última vez que lo hizo (para superarse)
     * @param version    número para el bloqueo optimista: hay que mandarlo al registrar
     */
    public record Sesion(long id, long rutinaId, String rutina, int numeroVersion, LocalDate fecha, String estado, int version,
            Rutinas.Dia plan, List<SerieHecha> series, Map<Long, List<SerieHecha>> laVezPasada) {
    }

    public record Hoy(List<Rutinas.Detalle> rutinas, Long sesionEnCurso) {
    }

    public record EjercicioHecho(long ejercicioId, String nombre, String medida, int dias) {
    }

    /** Un punto del gráfico: lo mejor de ese día en ese ejercicio. */
    public record PuntoDeProgreso(LocalDate fecha, BigDecimal pesoMaximo, Integer repeticionesMaximas, Integer segundosMaximos,
            BigDecimal volumen, int series) {
    }

    /** Una serie a registrar. Repeticiones y segundos vacíos = borrar esa serie (el alumno se equivocó). */
    public record DatosSerie(Long rutinaEjercicioId, Integer numero, Integer repeticiones, Integer segundos, BigDecimal peso,
            Integer version) {

        List<String> errores(String medida) {
            List<String> errores = new ArrayList<>();
            if (numero == null || numero < 1 || numero > MAXIMO_SERIES) {
                errores.add("numero: entre 1 y " + MAXIMO_SERIES);
            }
            if ("TIEMPO".equals(medida)) {
                if (repeticiones != null) {
                    errores.add("repeticiones: este ejercicio se mide en tiempo");
                }
                if (segundos != null && (segundos < 0 || segundos > 7200)) {
                    errores.add("segundos: entre 0 y 7200");
                }
            } else {
                if (segundos != null) {
                    errores.add("segundos: este ejercicio se mide en repeticiones");
                }
                if (repeticiones != null && (repeticiones < 0 || repeticiones > 500)) {
                    errores.add("repeticiones: entre 0 y 500");
                }
            }
            if (peso != null && (peso.signum() < 0 || peso.compareTo(new BigDecimal("999.99")) > 0 || peso.scale() > 2)) {
                errores.add("peso: entre 0 y 999,99 kg, con hasta 2 decimales");
            }
            return errores;
        }

        boolean borra() {
            return repeticiones == null && segundos == null;
        }
    }

    public sealed interface Resultado {
        /** @param version el número nuevo, para el próximo cambio */
        record Hecho(int version) implements Resultado {
        }

        record NoEncontrada() implements Resultado {
        }

        /** Otro dispositivo cambió la sesión antes: hay que recargar. */
        record Conflicto(int versionActual) implements Resultado {
        }

        record Invalido(List<String> errores) implements Resultado {
        }
    }

    private final BaseDelGimnasio base;
    private final Rutinas rutinas;
    private final Clock reloj;

    public Entrenamientos(BaseDelGimnasio base, Rutinas rutinas, Clock reloj) {
        this.base = base;
        this.rutinas = rutinas;
        this.reloj = reloj;
    }

    /** Lo que ve el alumno al entrar: sus rutinas publicadas y, si dejó una sesión abierta hoy, cuál. */
    public Hoy hoy(long alumnoId) {
        Long enCurso = base.jdbc().queryForList("""
                SELECT id FROM sesion_entrenamiento WHERE alumno_id = ? AND estado = 'EN_CURSO' AND fecha = ?
                ORDER BY id DESC LIMIT 1""", Long.class, alumnoId, hoy()).stream().findFirst().orElse(null);
        return new Hoy(rutinas.publicadasDe(alumnoId), enCurso);
    }

    /**
     * Empieza a entrenar un día de su rutina publicada. Si ya tiene abierta hoy una sesión de ese mismo día, devuelve
     * esa (tocar dos veces "Empezar" no duplica). Vacío si el día no es de una rutina publicada y activa del alumno.
     */
    public Optional<Long> empezar(long alumnoId, long diaId, String origen) {
        boolean disponible = !base.jdbc().queryForList("""
                SELECT d.id FROM rutina_dia d JOIN rutina_version v ON v.id = d.version_id AND v.estado = 'PUBLICADA'
                JOIN rutina r ON r.id = v.rutina_id AND r.estado = 'ACTIVA'
                WHERE d.id = ? AND r.alumno_id = ?""", Long.class, diaId, alumnoId).isEmpty();
        if (!disponible) {
            return Optional.empty();
        }
        LocalDate fecha = hoy();
        return Optional.of(base.enTransaccion(() -> {
            // Bloquea al alumno: dos toques simultáneos no crean dos sesiones.
            base.jdbc().queryForList("SELECT id FROM alumno WHERE id = ? FOR UPDATE", Long.class, alumnoId);
            Optional<Long> abierta = base.jdbc().queryForList("""
                    SELECT id FROM sesion_entrenamiento
                    WHERE alumno_id = ? AND dia_id = ? AND fecha = ? AND estado = 'EN_CURSO'""", Long.class,
                    alumnoId, diaId, fecha).stream().findFirst();
            if (abierta.isPresent()) {
                return abierta.get();
            }
            base.jdbc().update("INSERT INTO sesion_entrenamiento (alumno_id, dia_id, fecha, origen) VALUES (?, ?, ?, ?)",
                    alumnoId, diaId, fecha, origen);
            return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }));
    }

    public Optional<Sesion> ver(long alumnoId, long sesionId) {
        record Cabecera(long rutinaId, String rutina, int numero, long versionId, long diaId, LocalDate fecha, String estado,
                int version) {
        }
        Optional<Cabecera> cabecera = base.jdbc().query("""
                SELECT r.id, r.nombre, v.numero, v.id, s.dia_id, s.fecha, s.estado, s.version
                FROM sesion_entrenamiento s JOIN rutina_dia d ON d.id = s.dia_id
                JOIN rutina_version v ON v.id = d.version_id JOIN rutina r ON r.id = v.rutina_id
                WHERE s.id = ? AND s.alumno_id = ?""", (rs, n) -> new Cabecera(rs.getLong(1), rs.getString(2), rs.getInt(3),
                rs.getLong(4), rs.getLong(5), rs.getObject(6, LocalDate.class), rs.getString(7), rs.getInt(8)),
                sesionId, alumnoId).stream().findFirst();
        return cabecera.map(c -> {
            Rutinas.Dia plan = rutinas.dias(c.versionId()).stream().filter(d -> d.id() == c.diaId()).findFirst().orElseThrow();
            List<SerieHecha> series = base.jdbc().query("""
                    SELECT rutina_ejercicio_id, numero, repeticiones, segundos, peso FROM serie_realizada
                    WHERE sesion_id = ? ORDER BY rutina_ejercicio_id, numero""", (rs, n) -> serie(rs), sesionId);
            return new Sesion(sesionId, c.rutinaId(), c.rutina(), c.numero(), c.fecha(), c.estado(), c.version(), plan, series,
                    laVezPasada(alumnoId, sesionId, plan));
        });
    }

    /**
     * Registra (o corrige, o borra) una serie. Con la sesión bloqueada: compara el número de versión que trae el pedido
     * con el actual; si no coincide, otro dispositivo escribió antes y se devuelve conflicto en vez de pisarlo.
     */
    public Resultado registrar(long alumnoId, long sesionId, DatosSerie datos) {
        if (datos.rutinaEjercicioId() == null || datos.version() == null) {
            return new Resultado.Invalido(List.of("rutinaEjercicioId y version: obligatorios"));
        }
        return base.<Resultado>enTransaccion(() -> {
            Optional<long[]> sesion = bloquear(alumnoId, sesionId);
            if (sesion.isEmpty()) {
                return new Resultado.NoEncontrada();
            }
            long diaId = sesion.get()[0];
            int version = (int) sesion.get()[1];
            Optional<Object[]> ejercicio = base.jdbc().query("""
                    SELECT re.ejercicio_id, e.medida FROM rutina_ejercicio re JOIN ejercicio e ON e.id = re.ejercicio_id
                    WHERE re.id = ? AND re.dia_id = ?""", (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2)},
                    datos.rutinaEjercicioId(), diaId).stream().findFirst();
            if (ejercicio.isEmpty()) {
                return new Resultado.Invalido(List.of("rutinaEjercicioId: no es de este día"));
            }
            List<String> errores = datos.errores((String) ejercicio.get()[1]);
            if (!errores.isEmpty()) {
                return new Resultado.Invalido(errores);
            }
            if (datos.version() != version) {
                return new Resultado.Conflicto(version);
            }
            if (datos.borra()) {
                base.jdbc().update("DELETE FROM serie_realizada WHERE sesion_id = ? AND rutina_ejercicio_id = ? AND numero = ?",
                        sesionId, datos.rutinaEjercicioId(), datos.numero());
            } else {
                base.jdbc().update("""
                        INSERT INTO serie_realizada (sesion_id, rutina_ejercicio_id, ejercicio_id, numero, repeticiones, segundos, peso)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE repeticiones = VALUES(repeticiones), segundos = VALUES(segundos), peso = VALUES(peso)
                        """, sesionId, datos.rutinaEjercicioId(), ejercicio.get()[0], datos.numero(), datos.repeticiones(),
                        datos.segundos(), datos.peso());
            }
            base.jdbc().update("UPDATE sesion_entrenamiento SET version = version + 1 WHERE id = ?", sesionId);
            return new Resultado.Hecho(version + 1);
        });
    }

    /** Termina la sesión. Si ya estaba terminada no cambia nada (repetir el pedido es inofensivo). */
    public Resultado terminar(long alumnoId, long sesionId, Integer versionEsperada) {
        return base.<Resultado>enTransaccion(() -> {
            Optional<long[]> sesion = bloquear(alumnoId, sesionId);
            if (sesion.isEmpty()) {
                return new Resultado.NoEncontrada();
            }
            int version = (int) sesion.get()[1];
            if (versionEsperada == null || versionEsperada != version) {
                return new Resultado.Conflicto(version);
            }
            int filas = base.jdbc().update("""
                    UPDATE sesion_entrenamiento SET estado = 'TERMINADA', terminada_en = CURRENT_TIMESTAMP(6), version = version + 1
                    WHERE id = ? AND estado = 'EN_CURSO'""", sesionId);
            return new Resultado.Hecho(version + filas);
        });
    }

    /** Los ejercicios que el alumno registró alguna vez, con en cuántos días distintos. */
    public List<EjercicioHecho> ejerciciosHechos(long alumnoId) {
        return base.jdbc().query("""
                SELECT e.id, e.nombre, e.medida, COUNT(DISTINCT s.fecha)
                FROM serie_realizada sr JOIN sesion_entrenamiento s ON s.id = sr.sesion_id JOIN ejercicio e ON e.id = sr.ejercicio_id
                WHERE s.alumno_id = ? GROUP BY e.id, e.nombre, e.medida ORDER BY COUNT(DISTINCT s.fecha) DESC, e.nombre
                """, (rs, n) -> new EjercicioHecho(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4)), alumnoId);
    }

    /**
     * El progreso en un ejercicio del catálogo, de la rutina que sea: por día, el peso máximo, lo mejor en repeticiones
     * o tiempo, y el volumen (kilos × repeticiones). Los últimos 60 días entrenados, del más viejo al más nuevo.
     */
    public List<PuntoDeProgreso> progreso(long alumnoId, long ejercicioId) {
        List<PuntoDeProgreso> puntos = new ArrayList<>(base.jdbc().query("""
                SELECT s.fecha, MAX(sr.peso), MAX(sr.repeticiones), MAX(sr.segundos),
                       SUM(COALESCE(sr.peso, 0) * COALESCE(sr.repeticiones, 0)), COUNT(*)
                FROM serie_realizada sr JOIN sesion_entrenamiento s ON s.id = sr.sesion_id
                WHERE s.alumno_id = ? AND sr.ejercicio_id = ?
                GROUP BY s.fecha ORDER BY s.fecha DESC LIMIT 60
                """, (rs, n) -> new PuntoDeProgreso(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2),
                rs.getObject(3, Integer.class), rs.getObject(4, Integer.class), rs.getBigDecimal(5), rs.getInt(6)),
                alumnoId, ejercicioId));
        Collections.reverse(puntos);
        return puntos;
    }

    // ------------------------------------------------------------------ utilidades

    /** Bloquea la sesión del alumno y devuelve [dia_id, version]. */
    private Optional<long[]> bloquear(long alumnoId, long sesionId) {
        return base.jdbc().query("SELECT dia_id, version FROM sesion_entrenamiento WHERE id = ? AND alumno_id = ? FOR UPDATE",
                (rs, n) -> new long[] {rs.getLong(1), rs.getInt(2)}, sesionId, alumnoId).stream().findFirst();
    }

    /** Por cada ejercicio del día, las series de la sesión anterior más reciente en la que lo hizo. */
    private Map<Long, List<SerieHecha>> laVezPasada(long alumnoId, long sesionId, Rutinas.Dia plan) {
        Map<Long, List<SerieHecha>> resultado = new HashMap<>();
        for (long ejercicioId : plan.ejercicios().stream().map(Rutinas.EjercicioDelDia::ejercicioId).distinct().toList()) {
            List<SerieHecha> series = base.jdbc().query("""
                    SELECT sr.rutina_ejercicio_id, sr.numero, sr.repeticiones, sr.segundos, sr.peso FROM serie_realizada sr
                    WHERE sr.ejercicio_id = ? AND sr.sesion_id = (
                        SELECT MAX(s.id) FROM sesion_entrenamiento s JOIN serie_realizada x ON x.sesion_id = s.id
                        WHERE s.alumno_id = ? AND s.id < ? AND x.ejercicio_id = ?)
                    ORDER BY sr.numero""", (rs, n) -> serie(rs), ejercicioId, alumnoId, sesionId, ejercicioId);
            if (!series.isEmpty()) {
                resultado.put(ejercicioId, series);
            }
        }
        return resultado;
    }

    private static SerieHecha serie(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new SerieHecha(rs.getLong(1), rs.getInt(2), rs.getObject(3, Integer.class), rs.getObject(4, Integer.class),
                rs.getBigDecimal(5));
    }

    /** Hoy en la zona horaria del gimnasio (en la base todo es UTC; la fecha de entrenamiento es la local). */
    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ContextoGimnasio.actual().zonaHoraria()));
    }
}
