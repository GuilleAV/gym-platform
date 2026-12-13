package com.gimnasio.inscripcion;

import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.notificaciones.Correos;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * La revisión final de la ficha en el modo COMPLETO (INS-02, INS-03, UC-06, ADR-0014). La ficha enviada queda
 * EN_REVISION hasta que el personal:
 *
 * <ul>
 *   <li><b>aprueba</b> → alumno y cuenta ACTIVOS, rol ALUMNO (lo asigna el sistema, INS-05), correo de bienvenida;</li>
 *   <li><b>pide una corrección</b> → la ficha vuelve a FICHA_PENDIENTE con un enlace nuevo (o se corrige en el
 *       mostrador si no tiene correo); el motivo SÍ se le manda, porque tiene que saber qué arreglar;</li>
 *   <li><b>rechaza</b> → inscripción RECHAZADA y alumno INACTIVO; correo genérico, el motivo queda interno.</li>
 * </ul>
 *
 * <p>Cada paso bloquea la inscripción (FOR UPDATE): dos personas revisando a la vez no la resuelven dos veces.</p>
 */
@Service
public class RevisionDeFichas {

    public enum Resultado { HECHO, NO_ENCONTRADA }

    /** Datos de la inscripción en revisión, con la fila bloqueada. */
    private record EnRevision(long alumnoId, Long usuarioId, String email, String nombre) {
    }

    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final Invitaciones invitaciones;
    private final Correos correos;
    private final Auditoria auditoria;

    public RevisionDeFichas(BaseDelGimnasio base, ServicioUsuarios usuarios, Invitaciones invitaciones, Correos correos,
            Auditoria auditoria) {
        this.base = base;
        this.usuarios = usuarios;
        this.invitaciones = invitaciones;
        this.correos = correos;
        this.auditoria = auditoria;
    }

    public Resultado aprobar(long inscripcionId, String emailActor) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        Optional<EnRevision> hecho = base.enTransaccion(() -> {
            Optional<EnRevision> r = bloquear(inscripcionId);
            r.ifPresent(e -> {
                base.jdbc().update("UPDATE inscripcion SET estado = 'APROBADA', resuelta_por = ? WHERE id = ?", actorId,
                        inscripcionId);
                base.jdbc().update("UPDATE alumno SET estado = 'ACTIVO' WHERE id = ?", e.alumnoId());
                if (e.usuarioId() != null) {
                    usuarios.avanzarInscripcion(e.usuarioId(), "ACTIVO");
                    usuarios.asignarRol(usuarios.emailDe(e.usuarioId()).orElseThrow(), "ALUMNO");
                }
                auditoria.registrar(Auditoria.actor(actorId, emailActor), "FICHA_APROBADA", "inscripcion", inscripcionId, null);
            });
            return r;
        });
        hecho.filter(e -> e.email() != null).ifPresent(e -> correos.enviar(correoAprobada(e.email(), e.nombre())));
        return hecho.isPresent() ? Resultado.HECHO : Resultado.NO_ENCONTRADA;
    }

    /** @param motivo qué tiene que corregir (se le manda: si no, no sabe qué arreglar). Obligatorio. */
    public Resultado pedirCorreccion(long inscripcionId, String motivo, String emailActor, String urlBase) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        record Pedido(EnRevision datos, String token) {
        }
        Optional<Pedido> hecho = base.enTransaccion(() -> bloquear(inscripcionId).map(e -> {
            base.jdbc().update("UPDATE inscripcion SET estado = 'FICHA_PENDIENTE' WHERE id = ?", inscripcionId);
            base.jdbc().update("UPDATE alumno SET estado = 'FICHA_INCOMPLETA' WHERE id = ?", e.alumnoId());
            String token = e.email() == null ? null : invitaciones.nueva(inscripcionId);
            auditoria.registrar(Auditoria.actor(actorId, emailActor), "FICHA_CORRECCION_PEDIDA", "inscripcion",
                    inscripcionId, null);
            return new Pedido(e, token);
        }));
        hecho.filter(p -> p.token() != null).ifPresent(p -> correos.enviar(
                correoCorreccion(p.datos().email(), p.datos().nombre(), motivo.strip(), urlBase, p.token())));
        return hecho.isPresent() ? Resultado.HECHO : Resultado.NO_ENCONTRADA;
    }

    /** @param motivo interno: NO se le manda al interesado (ADR-0010 §1). */
    public Resultado rechazar(long inscripcionId, String motivo, String emailActor) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        String motivoLimpio = motivo == null || motivo.isBlank() ? null
                : motivo.strip().substring(0, Math.min(motivo.strip().length(), 500));
        Optional<EnRevision> hecho = base.enTransaccion(() -> {
            Optional<EnRevision> r = bloquear(inscripcionId);
            r.ifPresent(e -> {
                base.jdbc().update("UPDATE inscripcion SET estado = 'RECHAZADA', resuelta_por = ?, motivo_rechazo = ? WHERE id = ?",
                        actorId, motivoLimpio, inscripcionId);
                base.jdbc().update("UPDATE alumno SET estado = 'INACTIVO' WHERE id = ?", e.alumnoId());
                auditoria.registrar(Auditoria.actor(actorId, emailActor), "FICHA_RECHAZADA", "inscripcion", inscripcionId, null);
            });
            return r;
        });
        hecho.filter(e -> e.email() != null).ifPresent(e -> correos.enviar(correoRechazada(e.email(), e.nombre())));
        return hecho.isPresent() ? Resultado.HECHO : Resultado.NO_ENCONTRADA;
    }

    private Optional<EnRevision> bloquear(long inscripcionId) {
        return base.jdbc().query("""
                SELECT a.id, a.usuario_id, a.email, a.nombre FROM inscripcion i JOIN alumno a ON a.id = i.alumno_id
                WHERE i.id = ? AND i.estado = 'EN_REVISION' FOR UPDATE""",
                (rs, n) -> new EnRevision(rs.getLong(1), rs.getObject(2, Long.class), rs.getString(3), rs.getString(4)),
                inscripcionId).stream().findFirst();
    }

    static Correo correoAprobada(String para, String nombre) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        return new Correo(para, "¡Bienvenido/a a " + gimnasio + "!", """
                Hola %s,

                Revisamos tu ficha y ya estás inscripto/a en %s. Entrá con tu correo y la contraseña que elegiste.
                """.formatted(nombre, gimnasio), gimnasio);
    }

    static Correo correoCorreccion(String para, String nombre, String motivo, String urlBase, String token) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        return new Correo(para, "Falta corregir tu ficha en " + gimnasio, """
                Hola %s,

                Revisamos tu ficha en %s y hay algo para corregir:

                %s

                Corregila en este enlace (vence en %d días):

                %s
                """.formatted(nombre, gimnasio, motivo, Invitaciones.VIGENCIA.toDays(), urlBase + "/invitacion#t=" + token), gimnasio);
    }

    static Correo correoRechazada(String para, String nombre) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        return new Correo(para, "Tu inscripción en " + gimnasio, """
                Hola %s,

                Por ahora no podemos completar tu inscripción en %s. Si tenés dudas, acercate o comunicate con el gimnasio.
                """.formatted(nombre, gimnasio), gimnasio);
    }
}
