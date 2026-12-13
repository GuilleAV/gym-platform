package com.gimnasio.inscripcion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.notificaciones.Correos;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Solicitudes de inscripción que llegan desde la página pública (ADR-0010).
 *
 * <p>Recorrido: {@link #recibir} (formulario) → correo para confirmar → {@link #confirmar} → bandeja de la
 * recepción ({@link #pendientes}) → aprobar ({@link ServicioInscripcion#aprobarSolicitud}) o {@link #rechazar}.</p>
 *
 * <p>Regla de privacidad: lo que ve el que completa el formulario es SIEMPRE lo mismo, exista o no el correo.
 * Lo distinto pasa en el correo, que solo lee su dueño.</p>
 */
@Service
public class SolicitudesWeb {

    static final Duration VIGENCIA_CONFIRMACION = Duration.ofHours(24);
    static final Duration ESPERA_ENTRE_CORREOS = Duration.ofMinutes(10);
    static final int ENVIOS_POR_HORA_POR_IP = 5;
    private static final int BYTES_TOKEN = 32;
    private static final int BORRADO_POR_VEZ = 100;

    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final ServicioInscripcion inscripciones;
    private final Correos correos;
    private final Auditoria auditoria;
    private final Clock reloj;
    private final SecureRandom azar = new SecureRandom();

    public SolicitudesWeb(BaseDelGimnasio base, ServicioUsuarios usuarios, ServicioInscripcion inscripciones,
            Correos correos, Auditoria auditoria, Clock reloj) {
        this.base = base;
        this.usuarios = usuarios;
        this.inscripciones = inscripciones;
        this.correos = correos;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** Validación del formulario: los datos del mostrador, pero con el correo obligatorio. */
    public List<String> errores(DatosMostrador datos) {
        List<String> errores = new java.util.ArrayList<>(datos.errores(inscripciones.hoy()));
        if ((datos.email() == null || datos.email().isBlank()) && errores.stream().noneMatch(e -> e.startsWith("email"))) {
            errores.add("email: obligatorio");
        }
        return errores;
    }

    /** ¿Esta IP ya mandó demasiados formularios en la última hora? Si no, anota este envío. */
    public boolean superaElLimite(String ip) {
        long ahora = reloj.millis();
        String ipHash = sha256(ip == null ? "desconocida" : ip.strip().toLowerCase(Locale.ROOT));
        base.jdbc().update("DELETE FROM envio_formulario WHERE creado_ms < ? LIMIT " + BORRADO_POR_VEZ,
                ahora - Duration.ofDays(1).toMillis());
        Integer recientes = base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM envio_formulario WHERE ip_hash = ? AND creado_ms > ?", Integer.class, ipHash,
                ahora - Duration.ofHours(1).toMillis());
        if (recientes != null && recientes >= ENVIOS_POR_HORA_POR_IP) {
            return true;
        }
        base.jdbc().update("INSERT INTO envio_formulario (ip_hash, creado_ms) VALUES (?, ?)", ipHash, ahora);
        return false;
    }

    /**
     * Recibe un formulario ya validado (datos, desafío antirrobots y límite por IP). Según el caso, manda el correo
     * para confirmar, el aviso de "ya tenés cuenta" o nada (si ya hay una solicitud abierta reciente). Quien llama
     * responde siempre lo mismo.
     *
     * @param urlBase https://dominio-del-gimnasio, para armar el enlace
     */
    public void recibir(DatosMostrador datos, String urlBase) {
        DatosMostrador d = datos.normalizados();
        long ahora = reloj.millis();
        base.jdbc().update("DELETE FROM solicitud_inscripcion WHERE estado = 'SIN_CONFIRMAR' AND expira_ms < ? LIMIT "
                + BORRADO_POR_VEZ, ahora);

        if (inscripciones.correoEnUso(d.email())) {
            correos.enviar(correoYaRegistrado(d.email(), d.nombre(), urlBase));
            return;
        }
        Optional<Object[]> abierta = base.jdbc().query(
                "SELECT id, estado, creada_ms FROM solicitud_inscripcion WHERE email_abierta = ?",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getLong(3)}, d.email()).stream().findFirst();

        String token = nuevoToken();
        if (abierta.isPresent()) {
            long id = (Long) abierta.get()[0];
            String estado = (String) abierta.get()[1];
            long ultimoCorreo = (Long) abierta.get()[2];
            if ("PENDIENTE".equals(estado) || ahora - ultimoCorreo < ESPERA_ENTRE_CORREOS.toMillis()) {
                return; // ya está en la bandeja, o le mandamos un correo hace poco: no lo llenamos de correos
            }
            // Pidió de nuevo (quizás perdió el correo): datos nuevos y un enlace nuevo; el anterior deja de servir.
            base.jdbc().update("""
                    UPDATE solicitud_inscripcion SET nombre = ?, apellido = ?, celular = ?, fecha_nacimiento = ?,
                        hash_token = ?, creada_ms = ?, expira_ms = ?
                    WHERE id = ? AND estado = 'SIN_CONFIRMAR'
                    """, d.nombre(), d.apellido(), d.celular(), d.fechaNacimiento(), sha256(token), ahora,
                    ahora + VIGENCIA_CONFIRMACION.toMillis(), id);
        } else {
            try {
                base.jdbc().update("""
                        INSERT INTO solicitud_inscripcion
                            (nombre, apellido, email, celular, fecha_nacimiento, estado, hash_token, creada_ms, expira_ms)
                        VALUES (?, ?, ?, ?, ?, 'SIN_CONFIRMAR', ?, ?, ?)
                        """, d.nombre(), d.apellido(), d.email(), d.celular(), d.fechaNacimiento(), sha256(token), ahora,
                        ahora + VIGENCIA_CONFIRMACION.toMillis());
            } catch (DuplicateKeyException alMismoTiempo) {
                return; // llegaron dos formularios con el mismo correo a la vez: la base dejó pasar uno solo
            }
        }
        correos.enviar(correoConfirmar(d.email(), d.nombre(), urlBase, token));
    }

    /**
     * El interesado abrió el enlace del correo: la solicitud pasa a la bandeja. Un solo UPDATE gasta el enlace y
     * comprueba que sirva (sin usar y sin vencer): dos clics a la vez no la confirman dos veces.
     *
     * @return true si se confirmó; false si el enlace no existe, venció o ya se usó
     */
    public boolean confirmar(String token) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return false;
        }
        long ahora = reloj.millis();
        String hash = sha256(token.strip());
        Optional<Long> id = base.jdbc().queryForList(
                "SELECT id FROM solicitud_inscripcion WHERE hash_token = ? AND estado = 'SIN_CONFIRMAR' AND expira_ms > ?",
                Long.class, hash, ahora).stream().findFirst();
        if (id.isEmpty()) {
            return false;
        }
        int filas = base.jdbc().update("""
                UPDATE solicitud_inscripcion SET estado = 'PENDIENTE', confirmada_ms = ?, hash_token = NULL
                WHERE id = ? AND hash_token = ? AND estado = 'SIN_CONFIRMAR'
                """, ahora, id.get(), hash);
        if (filas == 1) {
            auditoria.registrar("web", "SOLICITUD_CONFIRMADA", "solicitud_inscripcion", id.get(), null);
        }
        return filas == 1;
    }

    /**
     * Carga una solicitud ya confirmada, directo en la bandeja (sin formulario, desafío ni correo). Solo para el
     * contenido de ejemplo del perfil demo: nunca se llama desde la web.
     */
    public void cargarConfirmada(DatosMostrador datos) {
        DatosMostrador d = datos.normalizados();
        long ahora = reloj.millis();
        try {
            base.jdbc().update("""
                    INSERT INTO solicitud_inscripcion
                        (nombre, apellido, email, celular, fecha_nacimiento, estado, creada_ms, expira_ms, confirmada_ms)
                    VALUES (?, ?, ?, ?, ?, 'PENDIENTE', ?, ?, ?)
                    """, d.nombre(), d.apellido(), d.email(), d.celular(), d.fechaNacimiento(), ahora, ahora, ahora);
        } catch (DuplicateKeyException yaEstaba) {
            // ya hay una solicitud abierta con ese correo: no se duplica
        }
    }

    /** Una solicitud en la bandeja de la recepción. */
    public record Pendiente(long id, String nombre, String apellido, String email, String celular, LocalDate fechaNacimiento,
            boolean esMenor, long confirmadaMs) {
    }

    /** La bandeja: las solicitudes confirmadas que esperan respuesta, de la más vieja a la más nueva. */
    public List<Pendiente> pendientes() {
        LocalDate hoy = inscripciones.hoy();
        return base.jdbc().query("""
                SELECT id, nombre, apellido, email, celular, fecha_nacimiento, confirmada_ms FROM solicitud_inscripcion
                WHERE estado = 'PENDIENTE' ORDER BY confirmada_ms, id LIMIT 200
                """, (rs, n) -> {
            LocalDate nacimiento = rs.getObject("fecha_nacimiento", LocalDate.class);
            return new Pendiente(rs.getLong("id"), rs.getString("nombre"), rs.getString("apellido"), rs.getString("email"),
                    rs.getString("celular"), nacimiento, nacimiento.plusYears(DatosMostrador.MAYORIA_DE_EDAD).isAfter(hoy),
                    rs.getLong("confirmada_ms"));
        });
    }

    /**
     * Rechaza una solicitud de la bandeja. Al interesado le llega un correo genérico; el motivo queda interno.
     *
     * @return false si no existe o ya no estaba pendiente
     */
    public boolean rechazar(long id, String motivo, String emailActor) {
        Long actorId = usuarios.idDe(emailActor).orElse(null);
        String motivoLimpio = motivo == null || motivo.isBlank() ? null : motivo.strip();
        if (motivoLimpio != null && motivoLimpio.length() > 500) {
            motivoLimpio = motivoLimpio.substring(0, 500);
        }
        Optional<String[]> datos = base.jdbc().query("SELECT email, nombre FROM solicitud_inscripcion WHERE id = ? AND estado = 'PENDIENTE'",
                (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}, id).stream().findFirst();
        if (datos.isEmpty()) {
            return false;
        }
        int filas = base.jdbc().update("""
                UPDATE solicitud_inscripcion SET estado = 'RECHAZADA', resuelta_por = ?, resuelta_ms = ?, motivo_rechazo = ?
                WHERE id = ? AND estado = 'PENDIENTE'
                """, actorId, reloj.millis(), motivoLimpio, id);
        if (filas != 1) {
            return false; // otra persona de la recepción la resolvió recién
        }
        auditoria.registrar(Auditoria.actor(actorId, emailActor), "SOLICITUD_RECHAZADA", "solicitud_inscripcion", id, null);
        correos.enviar(correoRechazo(datos.get()[0], datos.get()[1]));
        return true;
    }

    // ------------------------------------------------------------------ correos

    /** El token va en el fragmento (#t=): el navegador no lo manda al servidor, no queda en logs (ADR-0007 §6). */
    static Correo correoConfirmar(String para, String nombre, String urlBase, String token) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        String texto = """
                Hola %s,

                Recibimos tu pedido para inscribirte en %s. Para confirmar que este correo es tuyo, abrí este enlace:

                %s

                El enlace vence en 24 horas. Después, el gimnasio revisa tu pedido y te escribe para que completes tu ficha.

                Si no fuiste vos, ignorá este mensaje: sin confirmar, el pedido se borra solo.
                """.formatted(nombre, gimnasio, urlBase + "/inscripcion/confirmar#t=" + token);
        return new Correo(para, "Confirmá tu correo para inscribirte en " + gimnasio, texto, gimnasio);
    }

    static Correo correoYaRegistrado(String para, String nombre, String urlBase) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        String texto = """
                Hola %s,

                Alguien pidió inscribirse en %s con este correo, pero ya está registrado.

                Si fuiste vos, no hace falta inscribirte de nuevo: entrá en %s/ingresar. Si no recordás tu contraseña,
                usá "Olvidé mi contraseña". Si tu inscripción quedó a medias, consultá en la recepción.

                Si no fuiste vos, ignorá este mensaje.
                """.formatted(nombre, gimnasio, urlBase);
        return new Correo(para, "Ya tenés una cuenta en " + gimnasio, texto, gimnasio);
    }

    static Correo correoRechazo(String para, String nombre) {
        String gimnasio = ContextoGimnasio.actual().nombre();
        String texto = """
                Hola %s,

                Gracias por tu interés en %s. Por ahora no podemos avanzar con tu inscripción por la web.

                Si querés, acercate a la recepción y lo vemos juntos.
                """.formatted(nombre, gimnasio);
        return new Correo(para, "Tu pedido de inscripción en " + gimnasio, texto, gimnasio);
    }

    // ------------------------------------------------------------------ utilidades

    private String nuevoToken() {
        byte[] bytes = new byte[BYTES_TOKEN];
        azar.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
