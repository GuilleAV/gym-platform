package com.gimnasio.plataforma;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Consulta de gimnasios del catálogo para OTROS módulos (API pública de plataforma).
 *
 * <p>Uso típico: un job o un arranque que necesita "entrar" a un gimnasio por su slug con
 * {@link ContextoGimnasio#ejecutarPara}. Nunca se usa con datos que mande un cliente HTTP: en un
 * request, el gimnasio sale del dominio.</p>
 */
@Component
public class Gimnasios {

    private final JdbcTemplate catalogo;

    public Gimnasios(JdbcTemplate catalogo) {
        this.catalogo = catalogo;
    }

    public Optional<GimnasioActual> activoPorSlug(String slug) {
        return catalogo.query("SELECT id, slug, nombre, zona_horaria FROM gimnasio WHERE slug = ? AND estado = 'ACTIVO'",
                (fila, n) -> new GimnasioActual(fila.getLong("id"), fila.getString("slug"), fila.getString("nombre"),
                        ZoneId.of(fila.getString("zona_horaria"))),
                slug).stream().findFirst();
    }

    /** El gimnasio ACTIVO con ese id (para tareas en segundo plano que recorren gimnasios), o vacío. */
    public Optional<GimnasioActual> activoPorId(long id) {
        return catalogo.query("SELECT id, slug, nombre, zona_horaria FROM gimnasio WHERE id = ? AND estado = 'ACTIVO'",
                (fila, n) -> new GimnasioActual(fila.getLong("id"), fila.getString("slug"), fila.getString("nombre"),
                        ZoneId.of(fila.getString("zona_horaria"))),
                id).stream().findFirst();
    }

    /** Los ids de los gimnasios ACTIVOS con la base lista (para recorrerlos en segundo plano). */
    public List<Long> idsActivos() {
        return catalogo.queryForList("SELECT g.id FROM gimnasio g JOIN gimnasio_conexion c ON c.gimnasio_id = g.id"
                + " WHERE g.estado = 'ACTIVO' AND c.estado = 'LISTA' ORDER BY g.id", Long.class);
    }

    /** ¿Existe un gimnasio con ese slug, en cualquier estado? */
    public boolean existe(String slug) {
        Integer cantidad = catalogo.queryForObject("SELECT COUNT(*) FROM gimnasio WHERE slug = ?", Integer.class, slug);
        return cantidad != null && cantidad > 0;
    }

    /** Todos los gimnasios del catálogo con sus dominios activos, ordenados por nombre (para el panel). */
    public List<ResumenGimnasio> listar() {
        return catalogo.query("""
                SELECT g.id, g.slug, g.nombre, g.estado,
                       GROUP_CONCAT(d.host ORDER BY d.host SEPARATOR ' ') AS dominios
                FROM gimnasio g LEFT JOIN gimnasio_dominio d ON d.gimnasio_id = g.id AND d.activo
                GROUP BY g.id, g.slug, g.nombre, g.estado
                ORDER BY g.nombre, g.id
                """, (fila, n) -> new ResumenGimnasio(fila.getLong("id"), fila.getString("slug"), fila.getString("nombre"),
                fila.getString("estado"),
                fila.getString("dominios") == null ? List.of() : List.of(fila.getString("dominios").split(" "))));
    }

    /** El primer dominio activo de un gimnasio ACTIVO (para mandar ahí al superadmin), o vacío. */
    public Optional<String> dominioDeActivo(long gimnasioId) {
        return catalogo.queryForList("""
                SELECT d.host FROM gimnasio g JOIN gimnasio_dominio d ON d.gimnasio_id = g.id AND d.activo
                WHERE g.id = ? AND g.estado = 'ACTIVO' ORDER BY d.id LIMIT 1""", String.class, gimnasioId)
                .stream().findFirst();
    }
}
