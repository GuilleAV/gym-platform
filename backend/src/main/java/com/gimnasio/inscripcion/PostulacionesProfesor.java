package com.gimnasio.inscripcion;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.InvitacionesDePersonal;
import com.gimnasio.identidad.ServicioPersonal;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.notificaciones.Correos;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.profesores.DatosProfesor;
import com.gimnasio.profesores.FichasDeProfesor;

/**
 * Postulaciones de profesores desde la página pública (UC-03, WEB-03, ADR-0013).
 *
 * <p>Mismo recorrido y mismas reglas de privacidad que {@link SolicitudesWeb}: formulario → correo para confirmar →
 * bandeja del administrador → aprobar (se lo invita al personal con el rol PROFESOR y se crea su ficha) o rechazar.
 * Lo que ve quien completa el formulario es siempre lo mismo, exista o no el correo.</p>
 */
@Service
public class PostulacionesProfesor {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern CELULAR = Pattern.compile("^\\+?[0-9 ()-]{6,20}$");
    private static final int BYTES_TOKEN = 32;
    private static final int BORRADO_POR_VEZ = 100;

    /** Lo que completa el postulante. */
    public record Formulario(String nombre, String apellido, String email, String celular, String formacion,
            String especialidades, String presentacion) {

        public List<String> errores() {
            List<String> errores = new ArrayList<>();
            obligatorio(errores, "nombre", nombre, 80);
            obligatorio(errores, "apellido", apellido, 80);
            if (email == null || email.isBlank() || email.strip().length() > 254 || !EMAIL.matcher(email.strip()).matches()) {
                errores.add("email: obligatorio, con formato válido");
            }
            if (celular == null || !CELULAR.matcher(celular.strip()).matches()) {
                errores.add("celular: entre 6 y 20 dígitos (puede tener +, espacios, guiones o paréntesis)");
            }
            obligatorio(errores, "formacion", formacion, 1000);
            obligatorio(errores, "especialidades", especialidades, 300);
            if (presentacion != null && presentacion.strip().length() > 1000) {
                errores.add("presentacion: hasta 1000 caracteres");
            }
            return errores;
        }

        Formulario normalizado() {
            return new Formulario(nombre.strip(), apellido.strip(), ServicioUsuarios.normalizarEmail(email), celular.strip(),
                    formacion.strip(), especialidades.strip(),
                    presentacion == null || presentacion.isBlank() ? null : presentacion.strip());
        }

        private static void obligatorio(List<String> errores, String campo, String valor, int maximo) {
            if (valor == null || valor.isBlank() || valor.strip().length() > maximo) {
                errores.add(campo + ": obligatorio, hasta " + maximo + " caracteres");
            }
        }
    }

    /** Una postulación en la bandeja del administrador. */
    public record Pendiente(long id, String nombre, String apellido, String email, String celular, String formacion,
            String especialidades, String presentacion, long confirmadaMs) {
    }

    public sealed interface Aprobacion {
        record Aprobada(long usuarioId) implements Aprobacion {
        }

        record NoEncontrada() implements Aprobacion {
        }

        /** El correo ya tiene una cuenta en el gimnasio (por ejemplo, es alumno). */
        record CuentaExistente() implements Aprobacion {
        }

        /** El superadmin desactivó el rol PROFESOR en este gimnasio. */
        record RolInactivo() implements Aprobacion {
        }
    }

    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final ServicioPersonal personal;
    private final FichasDeProfesor fichas;
    private final Correos correos;
    private final Auditoria auditoria;
    private final Clock reloj;
    private final SecureRandom azar = new SecureRandom();

    public PostulacionesProfesor(BaseDelGimnasio base, ServicioUsuarios usuarios, ServicioPersonal personal,
            FichasDeProfesor fichas, Correos correos, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.usuarios = usuarios;
        this.personal = personal;
        this.fichas = fichas;
        this.correos = correos;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /**
     * Recibe un formulario ya validado (datos, desafío antirrobots y límite por IP). Manda el correo para confirmar,
     * el aviso de "ya tenés cuenta" o nada (postulación abierta reciente). Quien llama responde siempre lo mismo.
     */
    public void recibir(Formulario formulario, String urlBase) {
        Formulario f = formulario.normalizado();
        long ahora = reloj.millis();
        base.jdbc().update("DELETE FROM postulacion_profesor WHERE estado = 'SIN_CONFIRMAR' AND expira_ms < ? LIMIT "
                + BORRADO_POR_VEZ, ahora);
        if (usuarios.idDe(f.email()).isPresent()) {
            correos.enviar(correoYaRegistrado(f.email(), f.nombre()));
            return;
        }
        Optional<Object[]> abierta = base.jdbc().query(
                "SELECT id, estado, creada_ms FROM postulacion_profesor WHERE email_abierta = ?",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getLong(3)}, f.email()).stream().findFirst();
        String token = nuevoToken();
        long vence = ahora + SolicitudesWeb.VIGENCIA_CONFIRMACION.toMillis();
        if (abierta.isPresent()) {
            long id = (Long) abierta.get()[0];
            if ("PENDIENTE".equals(abierta.get()[1])
                    || ahora - (Long) abierta.get()[2] < SolicitudesWeb.ESPERA_ENTRE_CORREOS.toMillis()) {
                return;
            }
            base.jdbc().update("""
                    UPDATE postulacion_profesor SET nombre = ?, apellido = ?, celular = ?, formacion = ?, especialidades = ?,
                        presentacion = ?, hash_token = ?, creada_ms = ?, expira_ms = ?
                    WHERE id = ? AND estado = 'SIN_CONFIRMAR'""", f.nombre(), f.apellido(), f.celular(), f.formacion(),
                    f.especialidades(), f.presentacion(), SolicitudesWeb.sha256(token), ahora, vence, id);
        } else {
            try {
                base.jdbc().update("""
                        INSERT INTO postulacion_profesor (nombre, apellido, email, celular, formacion, especialidades,
                            presentacion, estado, hash_token, creada_ms, expira_ms)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'SIN_CONFIRMAR', ?, ?, ?)""", f.nombre(), f.apellido(), f.email(),
                        f.celular(), f.formacion(), f.especialidades(), f.presentacion(), SolicitudesWeb.sha256(token), ahora, vence);
            } catch (DuplicateKeyException alMismoTiempo) {
                return;
            }
        }
        correos.enviar(correoConfirmar(f.email(), f.nombre(), urlBase, token));
    }

    /** El postulante abrió el enlace del correo: pasa a la bandeja. Un solo UPDATE gasta el enlace. */
    public boolean confirmar(String token) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return false;
        }
        String hash = SolicitudesWeb.sha256(token.strip());
        long ahora = reloj.millis();
        Optional<Long> id = base.jdbc().queryForList(
                "SELECT id FROM postulacion_profesor WHERE hash_token = ? AND estado = 'SIN_CONFIRMAR' AND expira_ms > ?",
                Long.class, hash, ahora).stream().findFirst();
        if (id.isEmpty()) {
            return false;
        }
        int filas = base.jdbc().update("""
                UPDATE postulacion_profesor SET estado = 'PENDIENTE', confirmada_ms = ?, hash_token = NULL
                WHERE id = ? AND hash_token = ? AND estado = 'SIN_CONFIRMAR'""", ahora, id.get(), hash);
        if (filas == 1) {
            auditoria.registrar("web", "POSTULACION_CONFIRMADA", "postulacion_profesor", id.get(), null);
        }
        return filas == 1;
    }

    public List<Pendiente> pendientes() {
        return base.jdbc().query("""
                SELECT id, nombre, apellido, email, celular, formacion, especialidades, presentacion, confirmada_ms
                FROM postulacion_profesor WHERE estado = 'PENDIENTE' ORDER BY confirmada_ms, id LIMIT 200
                """, (rs, n) -> new Pendiente(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getLong(9)));
    }

    /**
     * Aprueba: invita a la persona al personal con el rol PROFESOR (le llega el correo para elegir su contraseña) y
     * crea su ficha con lo que escribió. Todo en una transacción con la postulación bloqueada: dos administradores
     * aprobando a la vez no mandan dos invitaciones.
     */
    public Aprobacion aprobar(long id, String emailActor, String urlBase) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        String actor = Auditoria.actor(actorId, emailActor);
        try {
            return base.<Aprobacion>enTransaccion(() -> {
                Optional<Pendiente> p = base.jdbc().query("""
                        SELECT id, nombre, apellido, email, celular, formacion, especialidades, presentacion, confirmada_ms
                        FROM postulacion_profesor WHERE id = ? AND estado = 'PENDIENTE' FOR UPDATE
                        """, (rs, n) -> new Pendiente(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getLong(9)), id)
                        .stream().findFirst();
                if (p.isEmpty()) {
                    return new Aprobacion.NoEncontrada();
                }
                Pendiente d = p.get();
                personal.invitar(d.email(), d.nombre() + " " + d.apellido(), FichasDeProfesor.ROL, actor, urlBase);
                long usuarioId = usuarios.idDe(d.email()).orElseThrow();
                fichas.crearDesdePostulacion(usuarioId,
                        new DatosProfesor(d.celular(), d.formacion(), d.especialidades(), d.presentacion()));
                base.jdbc().update("""
                        UPDATE postulacion_profesor SET estado = 'APROBADA', resuelta_por = ?, resuelta_ms = ? WHERE id = ?""",
                        actorId, reloj.millis(), id);
                auditoria.registrar(actor, "POSTULACION_APROBADA", "postulacion_profesor", id, null);
                return new Aprobacion.Aprobada(usuarioId);
            });
        } catch (InvitacionesDePersonal.CuentaExistente e) {
            return new Aprobacion.CuentaExistente();
        } catch (ServicioPersonal.RolNoInvitable e) {
            return new Aprobacion.RolInactivo();
        }
    }

    /** Rechaza: correo genérico al postulante; el motivo queda interno. */
    public boolean rechazar(long id, String motivo, String emailActor) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        String motivoLimpio = motivo == null || motivo.isBlank() ? null : motivo.strip();
        if (motivoLimpio != null && motivoLimpio.length() > 500) {
            motivoLimpio = motivoLimpio.substring(0, 500);
        }
        Optional<String[]> datos = base.jdbc().query(
                "SELECT email, nombre FROM postulacion_profesor WHERE id = ? AND estado = 'PENDIENTE'",
                (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}, id).stream().findFirst();
        if (datos.isEmpty()) {
            return false;
        }
        int filas = base.jdbc().update("""
                UPDATE postulacion_profesor SET estado = 'RECHAZADA', resuelta_por = ?, resuelta_ms = ?, motivo_rechazo = ?
                WHERE id = ? AND estado = 'PENDIENTE'""", actorId, reloj.millis(), motivoLimpio, id);
        if (filas != 1) {
            return false;
        }
        auditoria.registrar(Auditoria.actor(actorId, emailActor), "POSTULACION_RECHAZADA", "postulacion_profesor", id, null);
        correos.enviar(correoRechazo(datos.get()[0], datos.get()[1]));
        return true;
    }

    /** Solo para el contenido de ejemplo (perfil demo): una postulación ya confirmada, directo en la bandeja. */
    public void cargarConfirmada(Formulario formulario) {
        Formulario f = formulario.normalizado();
        long ahora = reloj.millis();
        try {
            base.jdbc().update("""
                    INSERT INTO postulacion_profesor (nombre, apellido, email, celular, formacion, especialidades, presentacion,
                        estado, creada_ms, expira_ms, confirmada_ms)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDIENTE', ?, ?, ?)""", f.nombre(), f.apellido(), f.email(), f.celular(),
                    f.formacion(), f.especialidades(), f.presentacion(), ahora, ahora, ahora);
        } catch (DuplicateKeyException yaEstaba) {
            // ya hay una abierta con ese correo
        }
    }

    // ------------------------------------------------------------------ correos

    static Correo correoConfirmar(String para, String nombre, String urlBase, String token) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        String texto = """
                Hola %s,

                Recibimos tu postulación para trabajar como profesor/a en %s. Para confirmar que este correo es tuyo, abrí
                este enlace:

                %s

                El enlace vence en 24 horas. Después, el gimnasio revisa tu postulación y te escribe.

                Si no fuiste vos, ignorá este mensaje: sin confirmar, la postulación se borra sola.
                """.formatted(nombre, gimnasio, urlBase + "/postulacion/confirmar#t=" + token);
        return new Correo(para, "Confirmá tu correo para postularte en " + gimnasio, texto, gimnasio);
    }

    static Correo correoYaRegistrado(String para, String nombre) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        String texto = """
                Hola %s,

                Alguien envió una postulación para trabajar en %s con este correo, pero ya tiene una cuenta en el gimnasio.

                Si fuiste vos, hablá directamente con la administración del gimnasio. Si no fuiste vos, ignorá este mensaje.
                """.formatted(nombre, gimnasio);
        return new Correo(para, "Tu postulación en " + gimnasio, texto, gimnasio);
    }

    static Correo correoRechazo(String para, String nombre) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        String texto = """
                Hola %s,

                Gracias por tu interés en trabajar en %s. Por ahora no vamos a avanzar con tu postulación.

                Guardamos tus datos solo para esta decisión. Si más adelante hay una búsqueda, podés volver a postularte.
                """.formatted(nombre, gimnasio);
        return new Correo(para, "Tu postulación en " + gimnasio, texto, gimnasio);
    }

    private String nuevoToken() {
        byte[] bytes = new byte[BYTES_TOKEN];
        azar.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
