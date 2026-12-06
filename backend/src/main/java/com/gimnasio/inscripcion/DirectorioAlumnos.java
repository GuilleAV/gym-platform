package com.gimnasio.inscripcion;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Los alumnos del gimnasio actual, para otros módulos (por ejemplo, el profesor elige a quién armarle una rutina).
 * Es la puerta pública: nadie de afuera lee la tabla {@code alumno} directamente.
 */
@Service
public class DirectorioAlumnos {

    public record Alumno(long id, String nombre, String apellido, String email, String estado) {
    }

    private final BaseDelGimnasio base;

    public DirectorioAlumnos(BaseDelGimnasio base) {
        this.base = base;
    }

    /** Busca por nombre, apellido o correo (sin importar acentos ni mayúsculas). Hasta 50, por apellido. */
    public List<Alumno> buscar(String texto) {
        StringBuilder sql = new StringBuilder("SELECT id, nombre, apellido, email, estado FROM alumno WHERE estado <> 'INACTIVO'");
        List<Object> parametros = new ArrayList<>();
        if (texto != null && !texto.isBlank()) {
            String patron = "%" + texto.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            sql.append(" AND (CONCAT(nombre, ' ', apellido) LIKE ? ESCAPE '!' OR CONCAT(apellido, ' ', nombre) LIKE ? ESCAPE '!'"
                    + " OR email LIKE ? ESCAPE '!')");
            parametros.add(patron);
            parametros.add(patron);
            parametros.add(patron);
        }
        sql.append(" ORDER BY apellido, nombre LIMIT 50");
        return base.jdbc().query(sql.toString(), (rs, n) -> new Alumno(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5)), parametros.toArray());
    }

    public Optional<Alumno> porId(long id) {
        return base.jdbc().query("SELECT id, nombre, apellido, email, estado FROM alumno WHERE id = ?",
                (rs, n) -> new Alumno(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), id)
                .stream().findFirst();
    }

    /** El alumno de una cuenta (el que inició sesión), si la cuenta es de un alumno. */
    public Optional<Long> idPorUsuario(long usuarioId) {
        return base.jdbc().queryForList("SELECT id FROM alumno WHERE usuario_id = ?", Long.class, usuarioId).stream().findFirst();
    }

    /**
     * El alumno ACTIVO con ese DNI (para el kiosco, ADR-0016). Se comparan sin puntos ni espacios ("30.123.456" =
     * "30123456"). Si hubiera dos alumnos con el mismo DNI no se elige ninguno: mejor no entrar que entrar como otro.
     */
    public Optional<Long> idActivoPorDni(String dni) {
        if (dni == null) {
            return Optional.empty();
        }
        String limpio = dni.replaceAll("[.\\s]", "");
        if (!limpio.matches("[0-9A-Za-z]{6,15}")) {
            return Optional.empty();
        }
        List<Long> ids = base.jdbc().queryForList(
                "SELECT id FROM alumno WHERE REPLACE(REPLACE(dni, '.', ''), ' ', '') = ? AND estado = 'ACTIVO' LIMIT 2",
                Long.class, limpio);
        return ids.size() == 1 ? Optional.of(ids.get(0)) : Optional.empty();
    }
}
