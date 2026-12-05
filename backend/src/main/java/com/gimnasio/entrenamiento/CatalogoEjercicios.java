package com.gimnasio.entrenamiento;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * El catálogo de ejercicios del gimnasio actual (ADR-0012, RUT-01): los de fábrica (vienen con el sistema, iguales en
 * todos los gimnasios) y los propios. Los de fábrica no se editan; cualquiera se puede ocultar, nunca borrar.
 */
@Service
public class CatalogoEjercicios {

    public record Musculo(String codigo, String nombre, String grupo) {
    }

    public record Ejercicio(long id, String nombre, String descripcion, String equipo, String medida, String origen,
            String videoUrl, boolean activo, List<String> principales, List<String> secundarios) {
    }

    /** Resultado de editar u ocultar. */
    public enum Cambio { HECHO, NO_ENCONTRADO, DE_FABRICA, NOMBRE_REPETIDO }

    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final Auditoria auditoria;

    public CatalogoEjercicios(BaseDelGimnasio base, ServicioUsuarios usuarios, Auditoria auditoria) {
        this.base = base;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
    }

    public List<Musculo> musculos() {
        return base.jdbc().query("SELECT codigo, nombre, grupo FROM musculo ORDER BY FIELD(grupo, 'PECHO', 'ESPALDA',"
                + " 'HOMBROS', 'BRAZOS', 'CORE', 'PIERNAS', 'CARDIO'), nombre",
                (rs, n) -> new Musculo(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    public Set<String> codigosDeMusculos() {
        return musculos().stream().map(Musculo::codigo).collect(Collectors.toSet());
    }

    /**
     * Busca ejercicios. La búsqueda ignora mayúsculas y acentos ("biceps" encuentra "Bíceps"), gracias a la
     * intercalación de la base.
     *
     * @param texto        parte del nombre, o null
     * @param grupo        grupo muscular trabajado como principal (PECHO, PIERNAS…), o null
     * @param incluirOcultos si true, también los ocultos (para la pantalla de administración del catálogo)
     */
    public List<Ejercicio> buscar(String texto, String grupo, boolean incluirOcultos) {
        StringBuilder sql = new StringBuilder("""
                SELECT e.id, e.nombre, e.descripcion, e.equipo, e.medida, e.origen, e.video_url, e.activo FROM ejercicio e
                WHERE 1 = 1""");
        List<Object> parametros = new ArrayList<>();
        if (!incluirOcultos) {
            sql.append(" AND e.activo");
        }
        if (texto != null && !texto.isBlank()) {
            sql.append(" AND e.nombre LIKE ? ESCAPE '!'");
            parametros.add("%" + texto.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        }
        if (grupo != null && !grupo.isBlank()) {
            sql.append(" AND EXISTS (SELECT 1 FROM ejercicio_musculo em JOIN musculo m ON m.codigo = em.musculo_codigo"
                    + " WHERE em.ejercicio_id = e.id AND em.tipo = 'PRINCIPAL' AND m.grupo = ?)");
            parametros.add(grupo);
        }
        sql.append(" ORDER BY e.nombre LIMIT 300");
        record Fila(long id, String nombre, String descripcion, String equipo, String medida, String origen, String video,
                boolean activo) {
        }
        List<Fila> filas = base.jdbc().query(sql.toString(), (rs, n) -> new Fila(rs.getLong(1), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getBoolean(8)),
                parametros.toArray());
        Map<Long, List<String[]>> musculos = musculosDe(filas.stream().map(Fila::id).toList());
        return filas.stream().map(f -> {
            List<String[]> m = musculos.getOrDefault(f.id(), List.of());
            return new Ejercicio(f.id(), f.nombre(), f.descripcion(), f.equipo(), f.medida(), f.origen(), f.video(),
                    f.activo(), codigos(m, "PRINCIPAL"), codigos(m, "SECUNDARIO"));
        }).toList();
    }

    /** Crea un ejercicio propio. Devuelve su id, o vacío si ya hay uno con ese nombre. */
    public java.util.Optional<Long> crear(DatosEjercicio datos, String emailActor) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        try {
            long id = base.enTransaccion(() -> {
                base.jdbc().update("""
                        INSERT INTO ejercicio (nombre, descripcion, equipo, medida, origen, video_url, creado_por)
                        VALUES (?, ?, ?, ?, 'GIMNASIO', ?, ?)""", datos.nombre(), datos.descripcion(), datos.equipo(),
                        datos.medida(), video(datos), actorId);
                long nuevo = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                guardarMusculos(nuevo, datos);
                return nuevo;
            });
            auditoria.registrar(Auditoria.actor(actorId, emailActor), "EJERCICIO_CREADO", "ejercicio", id, datos.nombre());
            return java.util.Optional.of(id);
        } catch (DuplicateKeyException nombreRepetido) {
            return java.util.Optional.empty();
        }
    }

    /** Edita un ejercicio propio (los de fábrica no se editan). */
    public Cambio editar(long id, DatosEjercicio datos, String emailActor) {
        String origen = origenDe(id);
        if (origen == null) {
            return Cambio.NO_ENCONTRADO;
        }
        if ("FABRICA".equals(origen)) {
            return Cambio.DE_FABRICA;
        }
        try {
            base.enTransaccion(() -> {
                base.jdbc().update("UPDATE ejercicio SET nombre = ?, descripcion = ?, equipo = ?, medida = ?, video_url = ?"
                        + " WHERE id = ? AND origen = 'GIMNASIO'", datos.nombre(), datos.descripcion(), datos.equipo(),
                        datos.medida(), video(datos), id);
                base.jdbc().update("DELETE FROM ejercicio_musculo WHERE ejercicio_id = ?", id);
                guardarMusculos(id, datos);
                return null;
            });
        } catch (DuplicateKeyException nombreRepetido) {
            return Cambio.NOMBRE_REPETIDO;
        }
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        auditoria.registrar(Auditoria.actor(actorId, emailActor), "EJERCICIO_EDITADO", "ejercicio", id, datos.nombre());
        return Cambio.HECHO;
    }

    /** Ocultar o volver a mostrar (sirve también para los de fábrica que el gimnasio no usa). */
    public Cambio cambiarVisible(long id, boolean activo, String emailActor) {
        int filas = base.jdbc().update("UPDATE ejercicio SET activo = ? WHERE id = ?", activo, id);
        if (filas == 0) {
            return Cambio.NO_ENCONTRADO;
        }
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        auditoria.registrar(Auditoria.actor(actorId, emailActor), activo ? "EJERCICIO_MOSTRADO" : "EJERCICIO_OCULTADO",
                "ejercicio", id, null);
        return Cambio.HECHO;
    }

    // ------------------------------------------------------------------ utilidades

    private String origenDe(long id) {
        return base.jdbc().queryForList("SELECT origen FROM ejercicio WHERE id = ?", String.class, id).stream()
                .findFirst().orElse(null);
    }

    private void guardarMusculos(long id, DatosEjercicio datos) {
        for (String m : datos.principales()) {
            base.jdbc().update("INSERT INTO ejercicio_musculo (ejercicio_id, musculo_codigo, tipo) VALUES (?, ?, 'PRINCIPAL')", id, m);
        }
        for (String m : datos.secundarios()) {
            base.jdbc().update("INSERT INTO ejercicio_musculo (ejercicio_id, musculo_codigo, tipo) VALUES (?, ?, 'SECUNDARIO')", id, m);
        }
    }

    private static String video(DatosEjercicio datos) {
        String v = EnlaceDeVideo.validar(datos.videoUrl()).orElse("");
        return v.isEmpty() ? null : v;
    }

    private Map<Long, List<String[]>> musculosDe(List<Long> ids) {
        Map<Long, List<String[]>> resultado = new HashMap<>();
        if (ids.isEmpty()) {
            return resultado;
        }
        String marcas = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        base.jdbc().query("SELECT ejercicio_id, musculo_codigo, tipo FROM ejercicio_musculo WHERE ejercicio_id IN ("
                + marcas + ") ORDER BY musculo_codigo", rs -> {
                    resultado.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                            .add(new String[] {rs.getString(2), rs.getString(3)});
                }, ids.toArray());
        return resultado;
    }

    private static List<String> codigos(List<String[]> musculos, String tipo) {
        return musculos.stream().filter(m -> m[1].equals(tipo)).map(m -> m[0]).toList();
    }
}
