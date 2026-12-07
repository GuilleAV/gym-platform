package com.gimnasio.entrenamiento;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.DirectorioAlumnos;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Las rutinas de los alumnos del gimnasio actual (ADR-0012 §3, RUT-02): el profesor edita un borrador y lo publica;
 * cada publicación es una versión que no cambia nunca.
 */
@Service
public class Rutinas {

    // ------------------------------------------------------------------ lo que se muestra

    public record Resumen(long id, String nombre, String objetivo, String estado, Integer versionPublicada,
            boolean borradorPendiente, String actualizadaEn) {
    }

    public record Serie(int numero, Integer repeticiones, Integer segundos, BigDecimal pesoSugerido) {
    }

    /**
     * @param videoUrl    el que se muestra: el de la rutina si hay, si no el del ejercicio
     * @param videoPropio solo el de la rutina (para editarlo)
     * @param principales códigos de los músculos principales (para el mapa muscular, ADR-0017)
     * @param secundarios códigos de los músculos secundarios
     */
    public record EjercicioDelDia(long id, long ejercicioId, String nombre, String medida, String equipo, Integer descansoSeg,
            String nota, String videoUrl, String videoPropio, List<Serie> series, List<String> principales,
            List<String> secundarios) {
    }

    public record Dia(long id, String nombre, List<EjercicioDelDia> ejercicios) {
    }

    public record Version(long id, Integer numero, String estado, LocalDate vigenteDesde, LocalDate vigenteHasta,
            String publicadaEn, List<Dia> dias) {
    }

    public record ResumenVersion(long id, int numero, String publicadaEn) {
    }

    public record Detalle(long id, long alumnoId, String alumno, String nombre, String objetivo, String estado,
            Version publicada, Version borrador, List<ResumenVersion> versiones) {
    }

    /** Resultado de guardar o publicar. */
    public sealed interface Resultado {
        record Hecho() implements Resultado {
        }

        record NoEncontrada() implements Resultado {
        }

        record Archivada() implements Resultado {
        }

        record SinCambios() implements Resultado {
        }

        record Invalido(List<String> errores) implements Resultado {
        }
    }

    private final BaseDelGimnasio base;
    private final DirectorioAlumnos alumnos;
    private final ServicioUsuarios usuarios;
    private final Auditoria auditoria;

    public Rutinas(BaseDelGimnasio base, DirectorioAlumnos alumnos, ServicioUsuarios usuarios, Auditoria auditoria) {
        this.base = base;
        this.alumnos = alumnos;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
    }

    // ------------------------------------------------------------------ consultas

    public List<Resumen> deAlumno(long alumnoId) {
        return base.jdbc().query("""
                SELECT r.id, r.nombre, r.objetivo, r.estado, r.actualizada_en,
                       (SELECT numero FROM rutina_version v WHERE v.rutina_id = r.id AND v.estado = 'PUBLICADA') AS publicada,
                       EXISTS (SELECT 1 FROM rutina_version v WHERE v.rutina_id = r.id AND v.estado = 'BORRADOR') AS borrador
                FROM rutina r WHERE r.alumno_id = ? ORDER BY r.estado, r.actualizada_en DESC
                """, (rs, n) -> new Resumen(rs.getLong("id"), rs.getString("nombre"), rs.getString("objetivo"),
                rs.getString("estado"), (Integer) rs.getObject("publicada", Integer.class), rs.getBoolean("borrador"),
                rs.getObject("actualizada_en", Timestamp.class).toInstant().toString()), alumnoId);
    }

    public Optional<Detalle> ver(long rutinaId) {
        record Cabecera(long alumnoId, String alumno, String nombre, String objetivo, String estado) {
        }
        Optional<Cabecera> cabecera = base.jdbc().query("""
                SELECT r.alumno_id, CONCAT(a.nombre, ' ', a.apellido), r.nombre, r.objetivo, r.estado
                FROM rutina r JOIN alumno a ON a.id = r.alumno_id WHERE r.id = ?
                """, (rs, n) -> new Cabecera(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)),
                rutinaId).stream().findFirst();
        return cabecera.map(c -> new Detalle(rutinaId, c.alumnoId(), c.alumno(), c.nombre(), c.objetivo(), c.estado(),
                versionEnEstado(rutinaId, "PUBLICADA").orElse(null), versionEnEstado(rutinaId, "BORRADOR").orElse(null),
                base.jdbc().query("""
                        SELECT id, numero, publicada_en FROM rutina_version
                        WHERE rutina_id = ? AND estado IN ('PUBLICADA', 'ANTERIOR') ORDER BY numero DESC
                        """, (rs, n) -> new ResumenVersion(rs.getLong(1), rs.getInt(2), instante(rs.getTimestamp(3))), rutinaId)));
    }

    /** La versión publicada de cada rutina activa de un alumno (lo que ve el alumno). */
    public List<Detalle> publicadasDe(long alumnoId) {
        List<Long> ids = base.jdbc().queryForList("""
                SELECT r.id FROM rutina r JOIN rutina_version v ON v.rutina_id = r.id AND v.estado = 'PUBLICADA'
                WHERE r.alumno_id = ? AND r.estado = 'ACTIVA' ORDER BY v.publicada_en DESC
                """, Long.class, alumnoId);
        return ids.stream().map(id -> ver(id).orElseThrow())
                .map(d -> new Detalle(d.id(), d.alumnoId(), d.alumno(), d.nombre(), d.objetivo(), d.estado(), d.publicada(),
                        null, List.of()))
                .toList();
    }

    // ------------------------------------------------------------------ cambios

    /** Crea una rutina vacía para un alumno. Vacío si el alumno no existe. */
    public Optional<Long> crear(long alumnoId, String nombre, String objetivo, String emailActor) {
        if (alumnos.porId(alumnoId).isEmpty()) {
            return Optional.empty();
        }
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        long id = base.enTransaccion(() -> {
            base.jdbc().update("INSERT INTO rutina (alumno_id, nombre, objetivo, creada_por) VALUES (?, ?, ?, ?)",
                    alumnoId, nombre, objetivo, actorId);
            return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        });
        auditoria.registrar(Auditoria.actor(actorId, emailActor), "RUTINA_CREADA", "rutina", id, nombre);
        return Optional.of(id);
    }

    public boolean cambiarDatos(long rutinaId, String nombre, String objetivo) {
        return base.jdbc().update("UPDATE rutina SET nombre = ?, objetivo = ? WHERE id = ?", nombre, objetivo, rutinaId) == 1;
    }

    /** Archivar (deja de verla el alumno; el historial queda) o volver a activar. */
    public boolean cambiarEstado(long rutinaId, boolean activa, String emailActor) {
        int filas = base.jdbc().update("UPDATE rutina SET estado = ? WHERE id = ?", activa ? "ACTIVA" : "ARCHIVADA", rutinaId);
        if (filas == 1) {
            Long actorId = usuarios.idDe(emailActor).orElse(null);
            auditoria.registrar(Auditoria.actor(actorId, emailActor), activa ? "RUTINA_REACTIVADA" : "RUTINA_ARCHIVADA",
                    "rutina", rutinaId, null);
        }
        return filas == 1;
    }

    /**
     * Guarda el borrador entero (lo crea si no hay). Lo valida antes de tocar nada; en la base, se borran los días del
     * borrador y se vuelven a escribir, todo en una transacción.
     */
    public Resultado guardarBorrador(long rutinaId, ContenidoRutina contenido, String emailActor) {
        Optional<String> estado = estadoDe(rutinaId);
        if (estado.isEmpty()) {
            return new Resultado.NoEncontrada();
        }
        if ("ARCHIVADA".equals(estado.get())) {
            return new Resultado.Archivada();
        }
        List<String> errores = contenido.errores(medidas(contenido));
        if (!errores.isEmpty()) {
            return new Resultado.Invalido(errores);
        }
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        base.enTransaccion(() -> {
            base.jdbc().queryForList("SELECT id FROM rutina WHERE id = ? FOR UPDATE", Long.class, rutinaId);
            Long versionId = base.jdbc().queryForList(
                    "SELECT id FROM rutina_version WHERE rutina_id = ? AND estado = 'BORRADOR'", Long.class, rutinaId)
                    .stream().findFirst().orElse(null);
            if (versionId == null) {
                base.jdbc().update("INSERT INTO rutina_version (rutina_id, estado, vigente_desde, vigente_hasta, editada_por)"
                        + " VALUES (?, 'BORRADOR', ?, ?, ?)", rutinaId, contenido.vigenteDesde(), contenido.vigenteHasta(), actorId);
                versionId = ultimoId();
            } else {
                base.jdbc().update("UPDATE rutina_version SET vigente_desde = ?, vigente_hasta = ?, editada_por = ? WHERE id = ?",
                        contenido.vigenteDesde(), contenido.vigenteHasta(), actorId, versionId);
                base.jdbc().update("DELETE FROM rutina_dia WHERE version_id = ?", versionId);
            }
            escribirDias(versionId, contenido);
            base.jdbc().update("UPDATE rutina SET actualizada_en = CURRENT_TIMESTAMP(6) WHERE id = ?", rutinaId);
            return null;
        });
        return new Resultado.Hecho();
    }

    /** Descarta el borrador (la versión publicada queda como estaba). */
    public boolean descartarBorrador(long rutinaId) {
        return base.jdbc().update("DELETE FROM rutina_version WHERE rutina_id = ? AND estado = 'BORRADOR'", rutinaId) == 1;
    }

    /**
     * Publica el borrador: la publicada pasa a ANTERIOR y el borrador a PUBLICADA con el número siguiente. Con la fila
     * de la rutina bloqueada: si dos profesores publican a la vez, gana uno y el otro recibe "sin cambios".
     */
    public Resultado publicar(long rutinaId, String emailActor) {
        Optional<String> estado = estadoDe(rutinaId);
        if (estado.isEmpty()) {
            return new Resultado.NoEncontrada();
        }
        if ("ARCHIVADA".equals(estado.get())) {
            return new Resultado.Archivada();
        }
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        Integer numero = base.enTransaccion(() -> {
            base.jdbc().queryForList("SELECT id FROM rutina WHERE id = ? FOR UPDATE", Long.class, rutinaId);
            Long borrador = base.jdbc().queryForList(
                    "SELECT id FROM rutina_version WHERE rutina_id = ? AND estado = 'BORRADOR'", Long.class, rutinaId)
                    .stream().findFirst().orElse(null);
            if (borrador == null) {
                return null;
            }
            int siguiente = base.jdbc().queryForObject(
                    "SELECT COALESCE(MAX(numero), 0) + 1 FROM rutina_version WHERE rutina_id = ?", Integer.class, rutinaId);
            // Primero la publicada pasa a ANTERIOR: si no, chocaría con el UNIQUE de "una sola publicada".
            base.jdbc().update("UPDATE rutina_version SET estado = 'ANTERIOR' WHERE rutina_id = ? AND estado = 'PUBLICADA'", rutinaId);
            base.jdbc().update("""
                    UPDATE rutina_version SET estado = 'PUBLICADA', numero = ?, publicada_por = ?, publicada_en = CURRENT_TIMESTAMP(6)
                    WHERE id = ?""", siguiente, actorId, borrador);
            return siguiente;
        });
        if (numero == null) {
            return new Resultado.SinCambios();
        }
        auditoria.registrar(Auditoria.actor(actorId, emailActor), "RUTINA_PUBLICADA", "rutina", rutinaId, "versión " + numero);
        return new Resultado.Hecho();
    }

    // ------------------------------------------------------------------ utilidades

    private Optional<String> estadoDe(long rutinaId) {
        return base.jdbc().queryForList("SELECT estado FROM rutina WHERE id = ?", String.class, rutinaId).stream().findFirst();
    }

    private Map<Long, String> medidas(ContenidoRutina contenido) {
        Set<Long> ids = new java.util.HashSet<>();
        contenido.dias().stream().filter(java.util.Objects::nonNull).flatMap(d -> d.ejercicios().stream())
                .filter(e -> e != null && e.ejercicioId() != null).forEach(e -> ids.add(e.ejercicioId()));
        Map<Long, String> medidas = new HashMap<>();
        if (ids.isEmpty()) {
            return medidas;
        }
        String marcas = String.join(",", Collections.nCopies(ids.size(), "?"));
        base.jdbc().query("SELECT id, medida FROM ejercicio WHERE id IN (" + marcas + ")",
                rs -> {
                    medidas.put(rs.getLong(1), rs.getString(2));
                }, ids.toArray());
        return medidas;
    }

    private void escribirDias(long versionId, ContenidoRutina contenido) {
        for (int d = 0; d < contenido.dias().size(); d++) {
            ContenidoRutina.DiaPlan dia = contenido.dias().get(d);
            base.jdbc().update("INSERT INTO rutina_dia (version_id, orden, nombre) VALUES (?, ?, ?)", versionId, d + 1, dia.nombre());
            long diaId = ultimoId();
            for (int e = 0; e < dia.ejercicios().size(); e++) {
                ContenidoRutina.EjercicioPlan ej = dia.ejercicios().get(e);
                String video = EnlaceDeVideo.validar(ej.videoUrl()).orElse("");
                base.jdbc().update("""
                        INSERT INTO rutina_ejercicio (dia_id, orden, ejercicio_id, descanso_seg, nota, video_url)
                        VALUES (?, ?, ?, ?, ?, ?)""", diaId, e + 1, ej.ejercicioId(), ej.descansoSeg(), ej.nota(),
                        video.isEmpty() ? null : video);
                long ejercicioDelDia = ultimoId();
                for (int s = 0; s < ej.series().size(); s++) {
                    ContenidoRutina.SeriePlan serie = ej.series().get(s);
                    base.jdbc().update("""
                            INSERT INTO serie_planificada (rutina_ejercicio_id, numero, repeticiones, segundos, peso_sugerido)
                            VALUES (?, ?, ?, ?, ?)""", ejercicioDelDia, s + 1, serie.repeticiones(), serie.segundos(),
                            serie.pesoSugerido());
                }
            }
        }
    }

    private Optional<Version> versionEnEstado(long rutinaId, String estado) {
        return base.jdbc().query("""
                SELECT id, numero, estado, vigente_desde, vigente_hasta, publicada_en FROM rutina_version
                WHERE rutina_id = ? AND estado = ?""", (rs, n) -> new Object[] {rs.getLong(1), rs.getObject(2, Integer.class),
                rs.getString(3), rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class), rs.getTimestamp(6)},
                rutinaId, estado).stream().findFirst()
                .map(f -> new Version((Long) f[0], (Integer) f[1], (String) f[2], (LocalDate) f[3], (LocalDate) f[4],
                        instante((Timestamp) f[5]), dias((Long) f[0])));
    }

    /**
     * Los días de una versión, con sus ejercicios, series y músculos: cuatro consultas fijas, armadas en memoria (nunca
     * una consulta por ejercicio: con 40 ejercicios serían 40 viajes a la base).
     */
    public List<Dia> dias(long versionId) {
        Map<Long, String> nombresDeDia = new LinkedHashMap<>();
        base.jdbc().query("SELECT id, nombre FROM rutina_dia WHERE version_id = ? ORDER BY orden",
                rs -> {
                    nombresDeDia.put(rs.getLong(1), rs.getString(2));
                }, versionId);
        Map<Long, List<Serie>> series = new HashMap<>();
        base.jdbc().query("""
                SELECT s.rutina_ejercicio_id, s.numero, s.repeticiones, s.segundos, s.peso_sugerido
                FROM serie_planificada s JOIN rutina_ejercicio re ON re.id = s.rutina_ejercicio_id
                JOIN rutina_dia d ON d.id = re.dia_id WHERE d.version_id = ? ORDER BY s.numero
                """, rs -> {
                    series.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new Serie(rs.getInt(2),
                            rs.getObject(3, Integer.class), rs.getObject(4, Integer.class), rs.getBigDecimal(5)));
                }, versionId);
        Map<Long, List<String>> principales = new HashMap<>();
        Map<Long, List<String>> secundarios = new HashMap<>();
        base.jdbc().query("""
                SELECT DISTINCT em.ejercicio_id, em.musculo_codigo, em.tipo
                FROM ejercicio_musculo em JOIN rutina_ejercicio re ON re.ejercicio_id = em.ejercicio_id
                JOIN rutina_dia d ON d.id = re.dia_id WHERE d.version_id = ? ORDER BY em.musculo_codigo
                """, rs -> {
                    var destino = "PRINCIPAL".equals(rs.getString(3)) ? principales : secundarios;
                    destino.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2));
                }, versionId);
        Map<Long, List<EjercicioDelDia>> porDia = new HashMap<>();
        base.jdbc().query("""
                SELECT re.id, re.dia_id, re.ejercicio_id, e.nombre, e.medida, e.equipo, re.descanso_seg, re.nota,
                       COALESCE(re.video_url, e.video_url), re.video_url
                FROM rutina_ejercicio re JOIN ejercicio e ON e.id = re.ejercicio_id
                JOIN rutina_dia d ON d.id = re.dia_id WHERE d.version_id = ? ORDER BY re.orden
                """, rs -> {
                    long id = rs.getLong(1);
                    long ejercicioId = rs.getLong(3);
                    porDia.computeIfAbsent(rs.getLong(2), k -> new ArrayList<>()).add(new EjercicioDelDia(id, ejercicioId,
                            rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, Integer.class), rs.getString(8),
                            rs.getString(9), rs.getString(10), series.getOrDefault(id, List.of()),
                            principales.getOrDefault(ejercicioId, List.of()), secundarios.getOrDefault(ejercicioId, List.of())));
                }, versionId);
        return nombresDeDia.entrySet().stream()
                .map(d -> new Dia(d.getKey(), d.getValue(), porDia.getOrDefault(d.getKey(), List.of()))).toList();
    }

    private long ultimoId() {
        Long id = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0 : id;
    }

    private static String instante(Timestamp momento) {
        return momento == null ? null : momento.toInstant().toString();
    }
}
