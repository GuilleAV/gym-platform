package com.gimnasio.identidad;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.notificaciones.Correos;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * El personal del gimnasio (paso 3): verlo, invitar gente nueva y reenviar invitaciones.
 *
 * <p><b>Quién es "personal":</b> todo el que tiene un rol activo que no sea ALUMNO. No hay una lista fija de roles
 * de personal en el código: si mañana el superadmin crea el rol NUTRICIONISTA, ya se puede invitar a un
 * nutricionista sin programar nada (ADR-0005: los roles son datos).</p>
 *
 * <p>La invitación es la misma que recibe el primer administrador ({@link InvitacionesDePersonal}): la persona elige
 * su contraseña y nadie más la conoce.</p>
 */
@Service
public class ServicioPersonal {

    /** El rol que nunca es personal: los alumnos entran por la inscripción, no por acá. */
    public static final String ROL_ALUMNO = "ALUMNO";
    /** Igual que con las invitaciones de alumnos: un reenvío por minuto, para no llenarle la casilla a nadie. */
    public static final Duration ESPERA_ENTRE_REENVIOS = Duration.ofMinutes(1);

    /** Alguien del personal, como lo ve el administrador. */
    public record Miembro(long id, String email, String nombre, String estado, List<String> roles, String invitacion) {
        public Miembro {
            roles = List.copyOf(roles);
        }
    }

    /** Un rol al que se puede invitar. */
    public record RolInvitable(String codigo, String nombre) {
    }

    public enum Reenvio { ENVIADO, NO_EXISTE, NO_CORRESPONDE, ESPERAR }

    /** El rol pedido no existe, está inactivo o es ALUMNO. */
    public static class RolNoInvitable extends RuntimeException {
        RolNoInvitable() {
            super("Ese rol no existe o no es de personal");
        }
    }

    private final BaseDelGimnasio base;
    private final ServicioRoles roles;
    private final InvitacionesDePersonal invitaciones;
    private final Correos correos;
    private final Auditoria auditoria;
    private final Clock reloj;

    ServicioPersonal(BaseDelGimnasio base, ServicioRoles roles, InvitacionesDePersonal invitaciones, Correos correos,
            Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.roles = roles;
        this.invitaciones = invitaciones;
        this.correos = correos;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** Los roles activos a los que se puede invitar (todos menos ALUMNO). */
    public List<RolInvitable> rolesInvitables() {
        return roles.listar().stream().filter(r -> r.activo() && !ROL_ALUMNO.equals(r.codigo()))
                .map(r -> new RolInvitable(r.codigo(), r.nombre())).toList();
    }

    /**
     * Todo el personal del gimnasio, con el estado de su invitación: ACEPTADA (ya entra), PENDIENTE (todavía puede
     * usar el enlace) o VENCIDA (hay que reenviarla).
     */
    public List<Miembro> listar() {
        long ahora = reloj.millis();
        return base.jdbc().query("""
                SELECT u.id, u.email, u.nombre, u.estado,
                       GROUP_CONCAT(r.codigo ORDER BY r.codigo SEPARATOR ',') AS roles,
                       (SELECT COUNT(*) FROM invitacion_personal i
                         WHERE i.usuario_id = u.id AND i.usada_ms IS NULL AND i.expira_ms > ?) AS vigentes
                FROM usuario u
                JOIN usuario_rol ur ON ur.usuario_id = u.id
                JOIN rol r ON r.id = ur.rol_id AND r.activo AND r.codigo <> ?
                GROUP BY u.id, u.email, u.nombre, u.estado
                ORDER BY u.nombre, u.id
                """, (fila, n) -> new Miembro(fila.getLong("id"), fila.getString("email"), fila.getString("nombre"),
                fila.getString("estado"), List.of(fila.getString("roles").split(",")),
                !"INVITADO".equals(fila.getString("estado")) ? "ACEPTADA" : fila.getInt("vigentes") > 0 ? "PENDIENTE" : "VENCIDA"),
                ahora, ROL_ALUMNO);
    }

    /**
     * Invita a alguien al personal y le manda el correo.
     *
     * @param urlBase https://dominio-del-gimnasio, para armar el enlace
     * @throws RolNoInvitable                           si el rol no existe, está inactivo o es ALUMNO
     * @throws InvitacionesDePersonal.CuentaExistente si el correo ya tiene una cuenta en el gimnasio
     */
    public void invitar(String email, String nombre, String codigoRol, String actor, String urlBase) {
        RolInvitable rol = rolesInvitables().stream().filter(r -> r.codigo().equals(codigoRol)).findFirst()
                .orElseThrow(RolNoInvitable::new);
        String token = invitaciones.invitar(email, nombre.strip(), rol.codigo());
        auditoria.registrar(actor, "PERSONAL_INVITADO", "usuario", null, rol.codigo());
        enviar(ServicioUsuarios.normalizarEmail(email), nombre.strip(), rol.nombre(), urlBase, token);
    }

    /** Reenvía la invitación a alguien que todavía no la aceptó (por ejemplo, porque venció). */
    public Reenvio reenviar(long usuarioId, String actor, String urlBase) {
        Optional<Miembro> miembro = listar().stream().filter(m -> m.id() == usuarioId).findFirst();
        if (miembro.isEmpty()) {
            return Reenvio.NO_EXISTE;
        }
        if (!"INVITADO".equals(miembro.get().estado())) {
            return Reenvio.NO_CORRESPONDE; // ya aceptó: si se olvidó la contraseña, usa "Olvidé mi contraseña"
        }
        Optional<Long> ultima = invitaciones.ultimaInvitacionMs(usuarioId);
        if (ultima.isPresent() && reloj.millis() - ultima.get() < ESPERA_ENTRE_REENVIOS.toMillis()) {
            return Reenvio.ESPERAR;
        }
        Optional<String> token = invitaciones.reinvitar(usuarioId);
        if (token.isEmpty()) {
            return Reenvio.NO_CORRESPONDE;
        }
        auditoria.registrar(actor, "INVITACION_PERSONAL_REENVIADA", "usuario", usuarioId, null);
        String rol = rolesInvitables().stream().filter(r -> miembro.get().roles().contains(r.codigo()))
                .map(RolInvitable::nombre).findFirst().orElse("personal");
        enviar(miembro.get().email(), miembro.get().nombre(), rol, urlBase, token.get());
        return Reenvio.ENVIADO;
    }

    /** El correo sale al final, con todo ya guardado. */
    private void enviar(String email, String nombre, String rol, String urlBase, String token) {
        correos.enviar(InvitacionesDePersonal.correo(email, nombre, ContextoGimnasio.actual().nombre(), rol,
                urlBase + "/bienvenida#t=" + token));
    }
}
