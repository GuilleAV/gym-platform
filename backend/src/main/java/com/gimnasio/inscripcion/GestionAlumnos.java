package com.gimnasio.inscripcion;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.comercial.Membresias;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * La lista de alumnos y su ficha, para la recepción y la administración (ALU-01, ADR-0014).
 *
 * <p>La baja no borra nada: el alumno queda INACTIVO (su historial de entrenamiento, documentos aceptados y
 * auditoría se conservan, y hay obligaciones de guardar algunos datos) y su cuenta queda suspendida.</p>
 */
@Service
public class GestionAlumnos {

    public static final Set<String> ESTADOS = Set.of("FICHA_INCOMPLETA", "EN_REVISION", "ACTIVO", "INACTIVO");
    public static final int POR_PAGINA = 25;

    public record Fila(long id, String nombre, String apellido, String email, String celular, String dni, String estado,
            boolean tieneCuenta) {
    }

    public record Pagina(List<Fila> alumnos, long total, int pagina, int porPagina) {
    }

    /** Todo lo de un alumno, para verlo y editarlo. */
    public record Detalle(long id, String nombre, String apellido, String email, String celular, LocalDate fechaNacimiento,
            boolean esMenor, String estado, boolean tieneCuenta, Long inscripcionId, String estadoInscripcion,
            DatosFicha ficha) {
    }

    /** Lo que se edita. El correo no: está atado a la cuenta (cambiarlo es otro trámite, con verificación). */
    public record Edicion(String nombre, String apellido, String celular, LocalDate fechaNacimiento, DatosFicha ficha) {

        List<String> errores(LocalDate hoy) {
            // Las mismas reglas que en el mostrador (el correo no cambia, así que no se valida).
            List<String> errores = new ArrayList<>(new DatosMostrador(nombre, apellido, null, celular, fechaNacimiento)
                    .errores(hoy));
            if (ficha != null) {
                errores.addAll(ficha.erroresDeFormato());
            }
            return errores;
        }
    }

    public enum Cambio { HECHO, NO_ENCONTRADO, NO_CORRESPONDE }

    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final ServicioInscripcion inscripciones;
    private final Auditoria auditoria;
    private final Membresias membresias;

    public GestionAlumnos(BaseDelGimnasio base, ServicioUsuarios usuarios, ServicioInscripcion inscripciones,
            Auditoria auditoria, Membresias membresias) {
        this.base = base;
        this.usuarios = usuarios;
        this.inscripciones = inscripciones;
        this.auditoria = auditoria;
        this.membresias = membresias;
    }

    /**
     * Busca por nombre, apellido, correo, DNI o celular (sin importar mayúsculas ni acentos), de a 25, ordenados por
     * apellido. {@code pagina} empieza en 0.
     */
    public Pagina listar(String texto, String estado, int pagina) {
        StringBuilder donde = new StringBuilder(" WHERE 1 = 1");
        List<Object> parametros = new ArrayList<>();
        if (texto != null && !texto.isBlank()) {
            String patron = "%" + escapar(texto.strip()) + "%";
            donde.append(" AND ").append("""
                    (CONCAT(a.nombre, ' ', a.apellido) LIKE ? ESCAPE '!' OR CONCAT(a.apellido, ' ', a.nombre) LIKE ? ESCAPE '!'
                          OR a.email LIKE ? ESCAPE '!' OR a.dni LIKE ? ESCAPE '!' OR a.celular LIKE ? ESCAPE '!')""");
            for (int i = 0; i < 5; i++) {
                parametros.add(patron);
            }
        }
        if (estado != null) {
            donde.append(" AND a.estado = ?");
            parametros.add(estado);
        }
        long total = base.jdbc().queryForObject("SELECT COUNT(*) FROM alumno a" + donde, Long.class, parametros.toArray());
        int desde = Math.max(pagina, 0) * POR_PAGINA;
        List<Object> conPagina = new ArrayList<>(parametros);
        conPagina.add(POR_PAGINA);
        conPagina.add(desde);
        List<Fila> filas = base.jdbc().query("""
                SELECT a.id, a.nombre, a.apellido, a.email, a.celular, a.dni, a.estado, a.usuario_id IS NOT NULL
                FROM alumno a""" + donde + " ORDER BY a.apellido, a.nombre, a.id LIMIT ? OFFSET ?",
                (rs, n) -> new Fila(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getBoolean(8)), conPagina.toArray());
        return new Pagina(filas, total, Math.max(pagina, 0), POR_PAGINA);
    }

    public Optional<Detalle> ver(long id) {
        LocalDate hoy = inscripciones.hoy();
        return base.jdbc().query("""
                SELECT a.id, a.nombre, a.apellido, a.email, a.celular, a.fecha_nacimiento, a.estado, a.usuario_id IS NOT NULL,
                       a.dni, a.direccion, a.emergencia_nombre, a.emergencia_telefono, a.objetivo, a.responsable_nombre,
                       a.responsable_dni, a.responsable_telefono, a.responsable_email, a.responsable_vinculo,
                       (SELECT i.id FROM inscripcion i WHERE i.alumno_id = a.id ORDER BY i.id DESC LIMIT 1),
                       (SELECT i.estado FROM inscripcion i WHERE i.alumno_id = a.id ORDER BY i.id DESC LIMIT 1)
                FROM alumno a WHERE a.id = ?""", (rs, n) -> {
            LocalDate nacimiento = rs.getObject(6, LocalDate.class);
            return new Detalle(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), nacimiento,
                    nacimiento.plusYears(DatosMostrador.MAYORIA_DE_EDAD).isAfter(hoy), rs.getString(7), rs.getBoolean(8),
                    rs.getObject(19, Long.class), rs.getString(20),
                    new DatosFicha(rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(13),
                            rs.getString(14), rs.getString(15), rs.getString(16), rs.getString(17), rs.getString(18)));
        }, id).stream().findFirst();
    }

    public List<String> erroresDe(Edicion edicion) {
        return edicion.errores(inscripciones.hoy());
    }

    /** Edita datos de contacto y ficha. Valida antes con {@link #erroresDe}. Queda en la auditoría. */
    public Cambio editar(long id, Edicion e, String actor) {
        DatosFicha f = (e.ficha() == null ? DatosFicha.vacia() : e.ficha()).normalizados();
        int filas = base.jdbc().update("""
                UPDATE alumno SET nombre = ?, apellido = ?, celular = ?, fecha_nacimiento = ?, dni = ?, direccion = ?,
                    emergencia_nombre = ?, emergencia_telefono = ?, objetivo = ?, responsable_nombre = ?, responsable_dni = ?,
                    responsable_telefono = ?, responsable_email = ?, responsable_vinculo = ?
                WHERE id = ?""", e.nombre().strip(), e.apellido().strip(), e.celular().strip(), e.fechaNacimiento(), f.dni(),
                f.direccion(), f.emergenciaNombre(), f.emergenciaTelefono(), f.objetivo(), f.responsableNombre(),
                f.responsableDni(), f.responsableTelefono(), f.responsableEmail(), f.responsableVinculo(), id);
        if (filas == 0) {
            return Cambio.NO_ENCONTRADO;
        }
        // No se guardan los datos en la auditoría (son personales): solo quién y cuándo.
        auditoria.registrar(actor, "ALUMNO_EDITADO", "alumno", id, null);
        return Cambio.HECHO;
    }

    /**
     * Baja: el alumno pasa a INACTIVO, su cuenta (si tiene) se suspende y pierde las sesiones abiertas, y su plan
     * mensual termina hoy (si no, la generación de cuotas le seguiría cobrando). Todo en la misma transacción.
     */
    public Cambio darDeBaja(long id, String motivo, String actor) {
        return base.<Cambio>enTransaccion(() -> {
            Optional<Object[]> fila = filaBloqueada(id);
            if (fila.isEmpty()) {
                return Cambio.NO_ENCONTRADO;
            }
            if (!"ACTIVO".equals(fila.get()[0])) {
                return Cambio.NO_CORRESPONDE;
            }
            base.jdbc().update("UPDATE alumno SET estado = 'INACTIVO' WHERE id = ?", id);
            if (fila.get()[1] != null) {
                usuarios.suspender((Long) fila.get()[1]);
            }
            membresias.terminarPorBaja(id, actor);
            auditoria.registrar(actor, "ALUMNO_BAJA", "alumno", id, motivoCorto(motivo));
            return Cambio.HECHO;
        });
    }

    /** Vuelve a activar a un alumno dado de baja (y su cuenta). */
    public Cambio reactivar(long id, String actor) {
        return base.<Cambio>enTransaccion(() -> {
            Optional<Object[]> fila = filaBloqueada(id);
            if (fila.isEmpty()) {
                return Cambio.NO_ENCONTRADO;
            }
            if (!"INACTIVO".equals(fila.get()[0])) {
                return Cambio.NO_CORRESPONDE;
            }
            base.jdbc().update("UPDATE alumno SET estado = 'ACTIVO' WHERE id = ?", id);
            if (fila.get()[1] != null) {
                usuarios.reactivar((Long) fila.get()[1]);
            }
            auditoria.registrar(actor, "ALUMNO_REACTIVADO", "alumno", id, null);
            return Cambio.HECHO;
        });
    }

    /** [estado, usuario_id] del alumno, con la fila bloqueada hasta el final de la transacción. */
    private Optional<Object[]> filaBloqueada(long id) {
        return base.jdbc().query("SELECT estado, usuario_id FROM alumno WHERE id = ? FOR UPDATE",
                (rs, n) -> new Object[] {rs.getString(1), rs.getObject(2, Long.class)}, id).stream().findFirst();
    }

    private static String motivoCorto(String motivo) {
        if (motivo == null || motivo.isBlank()) {
            return null;
        }
        String limpio = motivo.strip();
        return limpio.length() > 200 ? limpio.substring(0, 200) : limpio;
    }

    /** En un LIKE, % y _ son comodines: se escapan con ! para que busquen el carácter tal cual. */
    private static String escapar(String texto) {
        return texto.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
