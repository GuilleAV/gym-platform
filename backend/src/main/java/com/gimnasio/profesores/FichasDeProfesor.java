package com.gimnasio.profesores;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Las fichas de los profesores del gimnasio actual (PRO-01, ADR-0013).
 *
 * <p>"Profesor" = cuenta con el rol PROFESOR (lo que decide el acceso). La ficha es opcional: un profesor invitado
 * desde "Personal" aparece igual en la lista, con la ficha vacía, y se crea la primera vez que se guarda.</p>
 */
@Service
public class FichasDeProfesor {

    public static final String ROL = "PROFESOR";

    /**
     * @param estadoCuenta INVITADO (todavía no eligió contraseña), ACTIVO, …
     * @param tieneFicha   false si nunca se completó (los datos vienen vacíos)
     */
    public record Ficha(long usuarioId, String nombre, String email, String estadoCuenta, String celular, String formacion,
            String especialidades, String presentacion, boolean visibleEnWeb, boolean tieneFicha) {
    }

    private static final String CONSULTA = """
            SELECT u.id, u.nombre, u.email, u.estado, p.celular, p.formacion, p.especialidades, p.presentacion,
                   COALESCE(p.visible_en_web, FALSE) AS visible, p.usuario_id IS NOT NULL AS tiene
            FROM usuario u
            JOIN usuario_rol ur ON ur.usuario_id = u.id JOIN rol r ON r.id = ur.rol_id AND r.codigo = 'PROFESOR'
            LEFT JOIN profesor p ON p.usuario_id = u.id
            """;

    private final BaseDelGimnasio base;
    private final Auditoria auditoria;

    public FichasDeProfesor(BaseDelGimnasio base, Auditoria auditoria) {
        this.base = base;
        this.auditoria = auditoria;
    }

    /** Todos los profesores (con o sin ficha), por nombre. Los suspendidos no. */
    public List<Ficha> listar() {
        return base.jdbc().query(CONSULTA + " WHERE u.estado <> 'SUSPENDIDO' ORDER BY u.nombre",
                (rs, n) -> ficha(rs));
    }

    /** La ficha de un profesor. Vacío si esa cuenta no existe o no tiene el rol PROFESOR (no se revela cuál). */
    public Optional<Ficha> de(long usuarioId) {
        return base.jdbc().query(CONSULTA + " WHERE u.id = ?", (rs, n) -> ficha(rs), usuarioId).stream().findFirst();
    }

    /**
     * Guarda (o crea) la ficha. No toca "visible en la web": eso lo decide el administrador aparte.
     *
     * @return false si la cuenta no es de un profesor
     */
    public boolean guardar(long usuarioId, DatosProfesor datos, String actor) {
        if (de(usuarioId).isEmpty()) {
            return false;
        }
        escribir(usuarioId, datos.limpios());
        auditoria.registrar(actor, "PROFESOR_FICHA_EDITADA", "profesor", usuarioId, null);
        return true;
    }

    /** ¿Aparece en la página pública? Solo el administrador. */
    public boolean cambiarVisible(long usuarioId, boolean visible, String actor) {
        if (de(usuarioId).isEmpty()) {
            return false;
        }
        base.jdbc().update("""
                INSERT INTO profesor (usuario_id, visible_en_web) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE visible_en_web = VALUES(visible_en_web)""", usuarioId, visible);
        auditoria.registrar(actor, visible ? "PROFESOR_VISIBLE_EN_WEB" : "PROFESOR_OCULTO_EN_WEB", "profesor", usuarioId, null);
        return true;
    }

    /**
     * Crea la ficha con lo que el profesor escribió al postularse. Lo llama la aprobación de la postulación, en la
     * misma transacción en que se le asigna el rol.
     */
    public void crearDesdePostulacion(long usuarioId, DatosProfesor datos) {
        escribir(usuarioId, datos.limpios());
    }

    private void escribir(long usuarioId, DatosProfesor d) {
        base.jdbc().update("""
                INSERT INTO profesor (usuario_id, celular, formacion, especialidades, presentacion) VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE celular = VALUES(celular), formacion = VALUES(formacion),
                    especialidades = VALUES(especialidades), presentacion = VALUES(presentacion)
                """, usuarioId, d.celular(), d.formacion(), d.especialidades(), d.presentacion());
    }

    private static Ficha ficha(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Ficha(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getString(7), rs.getString(8), rs.getBoolean(9), rs.getBoolean(10));
    }
}
