package com.gimnasio.inscripcion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.antirrobots.SolucionadorAltcha;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

/** ADR-0010: inscripción pública desde la página del gimnasio, de punta a punta con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class InscripcionPublicaIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "pub-norte.localhost";
    private static final String SUR = "pub-sur.localhost";
    private static final Pattern CONFIRMAR = Pattern.compile("http://pub-norte\\.localhost/inscripcion/confirmar#t=([A-Za-z0-9_-]{43})");
    /** Cada envío sale de una IP distinta, salvo que el test elija una: si no, el límite por IP mezclaría los tests. */
    private static final AtomicInteger IPS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired JsonMapper json;

    private GimnasioActual norte;
    private GimnasioActual sur;
    private Cookie recepcionNorte;
    private Cookie alumnoNorte;
    private Cookie recepcionSur;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("pub-norte", "Pub Norte", NORTE);
        sur = alta("pub-sur", "Pub Sur", SUR);
        recepcionNorte = sesion(norte, NORTE, "recepcion@pub.com", "RECEPCION");
        alumnoNorte = sesion(norte, NORTE, "alumno@pub.com", "ALUMNO");
        recepcionSur = sesion(sur, SUR, "recepcion@pub.com", "RECEPCION");
    }

    // ------------------------------------------------------------ el recorrido completo

    @Test
    void formularioConfirmacionBandejaYAprobacionTerminanEnLaInvitacionDeLaFicha() throws Exception {
        solicitar(NORTE, formulario("Ana", "ana@web.com", "1990-05-10")).andExpect(status().isAccepted());

        // 1. Le llega el correo para confirmar, con el token en el fragmento (#t=).
        Correo confirmar = CorreosEnMemoria.ultimoPara("ana@web.com").orElseThrow();
        assertThat(confirmar.asunto()).isEqualTo("Confirmá tu correo para inscribirte en Pub Norte");
        String token = token(confirmar);
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM alumno WHERE email = 'ana@web.com'", Integer.class)))
                .as("todavía no es alumno: es una solicitud").isZero();
        assertThat(bandeja(NORTE, recepcionNorte)).as("sin confirmar, no llega a la bandeja").doesNotContain("ana@web.com");

        // 2. Confirma: entra a la bandeja.
        confirmar(NORTE, token).andExpect(status().isNoContent());
        String bandeja = bandeja(NORTE, recepcionNorte);
        assertThat(bandeja).contains("ana@web.com").contains("\"esMenor\":false");

        // 3. La recepción aprueba: se crea la inscripción (origen WEB) y sale la invitación para la ficha.
        long id = idSolicitud("ana@web.com");
        aprobar(NORTE, recepcionNorte, id).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("FICHA_PENDIENTE")).andExpect(jsonPath("$.invitacionEnviada").value(true));
        assertThat(CorreosEnMemoria.ultimoPara("ana@web.com").orElseThrow().asunto()).isEqualTo("Completá tu inscripción en Pub Norte");

        long recepcionId = enGimnasio(norte, () -> usuarios.idDe("recepcion@pub.com").orElseThrow());
        Map<String, Object> fila = enGimnasio(norte, () -> base.jdbc().queryForMap("""
                SELECT i.origen, i.cargada_por, i.resuelta_por, s.estado, s.inscripcion_id = i.id AS enlazada, u.estado AS cuenta
                FROM solicitud_inscripcion s JOIN inscripcion i ON i.id = s.inscripcion_id JOIN alumno a ON a.id = i.alumno_id
                JOIN usuario u ON u.id = a.usuario_id WHERE s.id = ?
                """, id));
        assertThat(fila.get("origen")).isEqualTo("WEB");
        assertThat(fila.get("cargada_por")).as("nadie del personal la cargó").isNull();
        assertThat(((Number) fila.get("resuelta_por")).longValue()).isEqualTo(recepcionId);
        assertThat(fila.get("estado")).isEqualTo("APROBADA");
        assertThat(fila.get("cuenta")).isEqualTo("INVITADO");
        assertThat(bandeja(NORTE, recepcionNorte)).as("ya no está en la bandeja").doesNotContain("ana@web.com");

        List<String> acciones = enGimnasio(norte, () -> base.jdbc().queryForList(
                "SELECT CONCAT(actor, ' ', accion) FROM auditoria WHERE recurso = 'solicitud_inscripcion' AND recurso_id = ? ORDER BY id",
                String.class, id));
        assertThat(acciones).containsExactly("web SOLICITUD_CONFIRMADA", "usuario:" + recepcionId + " SOLICITUD_APROBADA");
    }

    @Test
    void unMenorQuedaMarcadoEnLaBandeja() throws Exception {
        String hace15 = LocalDate.now(ZoneId.of("UTC")).minusYears(15).toString();
        solicitarYConfirmar(formulario("Leo", "leo@web.com", hace15));
        assertThat(bandeja(NORTE, recepcionNorte)).contains("\"email\":\"leo@web.com\"").contains("\"esMenor\":true");
    }

    // ------------------------------------------------------------ privacidad

    @Test
    void conUnCorreoYaRegistradoRespondeIgualYSoloAvisaPorCorreo() throws Exception {
        solicitar(NORTE, formulario("Otra", "recepcion@pub.com", "1990-01-01")).andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.ultimoPara("recepcion@pub.com").orElseThrow().asunto()).isEqualTo("Ya tenés una cuenta en Pub Norte");
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM solicitud_inscripcion WHERE email = 'recepcion@pub.com'", Integer.class))).isZero();
    }

    @Test
    void elFormularioDeUnGimnasioQuedaEnSuBaseYNoEnLaDeOtro() throws Exception {
        solicitarYConfirmar(formulario("Solo", "solo-norte@web.com", "1990-01-01"));
        assertThat(bandeja(SUR, recepcionSur)).doesNotContain("solo-norte@web.com");
        assertThat(enGimnasio(sur, () -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM solicitud_inscripcion WHERE email = 'solo-norte@web.com'", Integer.class))).isZero();
    }

    // ------------------------------------------------------------ robots y abusos

    @Test
    void sinDesafioOConUnoInventadoNoPasaYNoMandaNada() throws Exception {
        solicitar(NORTE, formulario("Sin", "sin-desafio@web.com", "1990-01-01").replace("ALTCHA", ""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("altcha:")));
        solicitarCon(NORTE, formulario("Mal", "mal-desafio@web.com", "1990-01-01"), "bm8tZXMtdW5hLXNvbHVjaW9u", null)
                .andExpect(status().isBadRequest());
        assertThat(CorreosEnMemoria.para("sin-desafio@web.com")).isEmpty();
        assertThat(CorreosEnMemoria.para("mal-desafio@web.com")).isEmpty();
    }

    @Test
    void cadaDesafioSirveUnaSolaVez() throws Exception {
        String resuelto = desafioResuelto(NORTE);
        solicitarCon(NORTE, formulario("Uno", "uno@web.com", "1990-01-01"), resuelto, null).andExpect(status().isAccepted());
        solicitarCon(NORTE, formulario("Dos", "dos@web.com", "1990-01-01"), resuelto, null).andExpect(status().isBadRequest());
        assertThat(CorreosEnMemoria.para("dos@web.com")).isEmpty();
    }

    @Test
    void elCampoTrampaLlenoRespondeIgualPeroNoHaceNada() throws Exception {
        String json = formulario("Robot", "robot@web.com", "1990-01-01").replace("\"sitioWeb\":\"\"", "\"sitioWeb\":\"http://spam.com\"");
        solicitar(NORTE, json).andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.para("robot@web.com")).isEmpty();
    }

    @Test
    void masDeCincoEnviosPorHoraDesdeLaMismaIpDa429() throws Exception {
        for (int i = 1; i <= SolicitudesWeb.ENVIOS_POR_HORA_POR_IP; i++) {
            solicitarCon(NORTE, formulario("Ip", "ip" + i + "@web.com", "1990-01-01"), desafioResuelto(NORTE), "10.99.0.1")
                    .andExpect(status().isAccepted());
        }
        solicitarCon(NORTE, formulario("Ip", "ip6@web.com", "1990-01-01"), desafioResuelto(NORTE), "10.99.0.1")
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "3600"));
        assertThat(CorreosEnMemoria.para("ip6@web.com")).isEmpty();
        // Otra IP no está afectada.
        solicitarCon(NORTE, formulario("Ip", "ip7@web.com", "1990-01-01"), desafioResuelto(NORTE), "10.99.0.2")
                .andExpect(status().isAccepted());
    }

    @Test
    void pedirDeNuevoEnmenosDeDiezMinutosNoMandaOtroCorreo_despuesSiYElEnlaceViejoDejaDeServir() throws Exception {
        solicitar(NORTE, formulario("Re", "re@web.com", "1990-01-01")).andExpect(status().isAccepted());
        String viejo = token(CorreosEnMemoria.ultimoPara("re@web.com").orElseThrow());
        solicitar(NORTE, formulario("Re", "re@web.com", "1990-01-01")).andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.para("re@web.com")).hasSize(1);

        enGimnasio(norte, () -> base.jdbc().update(
                "UPDATE solicitud_inscripcion SET creada_ms = creada_ms - 11 * 60000 WHERE email = 're@web.com'"));
        solicitar(NORTE, formulario("Re", "re@web.com", "1990-01-01")).andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.para("re@web.com")).hasSize(2);
        confirmar(NORTE, viejo).andExpect(status().isNotFound());
        confirmar(NORTE, token(CorreosEnMemoria.ultimoPara("re@web.com").orElseThrow())).andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------ datos y enlaces

    @Test
    void elCorreoEsObligatorioYUnErrorDeDatosNoGastaElDesafio() throws Exception {
        String resuelto = desafioResuelto(NORTE);
        solicitarCon(NORTE, formulario("Sin", null, "1990-01-01"), resuelto, null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores[0]").value("email: obligatorio"));
        solicitarCon(NORTE, "{\"nombre\":\"\",\"apellido\":\"P\",\"email\":\"mal\",\"celular\":\"x\",\"fechaNacimiento\":\"2999-01-01\"}",
                resuelto, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores.length()").value(4));
        // Corrige los datos y manda de nuevo con el MISMO desafío: sirve.
        solicitarCon(NORTE, formulario("Bien", "bien@web.com", "1990-01-01"), resuelto, null).andExpect(status().isAccepted());
    }

    @Test
    void elEnlaceDeConfirmacionSirveUnaVezYVence() throws Exception {
        solicitar(NORTE, formulario("Una", "una-vez@web.com", "1990-01-01")).andExpect(status().isAccepted());
        String token = token(CorreosEnMemoria.ultimoPara("una-vez@web.com").orElseThrow());
        confirmar(NORTE, token).andExpect(status().isNoContent());
        confirmar(NORTE, token).andExpect(status().isNotFound());

        solicitar(NORTE, formulario("Vence", "vence@web.com", "1990-01-01")).andExpect(status().isAccepted());
        String otro = token(CorreosEnMemoria.ultimoPara("vence@web.com").orElseThrow());
        enGimnasio(norte, () -> base.jdbc().update(
                "UPDATE solicitud_inscripcion SET expira_ms = expira_ms - 25 * 3600000 WHERE email = 'vence@web.com'"));
        confirmar(NORTE, otro).andExpect(status().isNotFound());
        confirmar(NORTE, "inventado").andExpect(status().isNotFound());
        // El token de Norte no confirma nada en Sur.
        solicitar(NORTE, formulario("Cruz", "cruz@web.com", "1990-01-01")).andExpect(status().isAccepted());
        confirmar(SUR, token(CorreosEnMemoria.ultimoPara("cruz@web.com").orElseThrow())).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ la bandeja

    @Test
    void rechazarAvisaConUnCorreoGenericoYElMotivoQuedaInterno() throws Exception {
        solicitarYConfirmar(formulario("Rocio", "rechazo@web.com", "1990-01-01"));
        long id = idSolicitud("rechazo@web.com");
        rechazar(NORTE, recepcionNorte, id, "datos falsos").andExpect(status().isNoContent());

        Correo aviso = CorreosEnMemoria.ultimoPara("rechazo@web.com").orElseThrow();
        assertThat(aviso.asunto()).isEqualTo("Tu pedido de inscripción en Pub Norte");
        assertThat(aviso.texto()).doesNotContain("datos falsos");
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT motivo_rechazo FROM solicitud_inscripcion WHERE id = ?", String.class, id))).isEqualTo("datos falsos");
        rechazar(NORTE, recepcionNorte, id, null).andExpect(status().isNotFound());
        aprobar(NORTE, recepcionNorte, id).andExpect(status().isNotFound());
        // Rechazada, puede volver a pedir (la solicitud vieja ya no está "abierta").
        solicitar(NORTE, formulario("Rocio", "rechazo@web.com", "1990-01-01")).andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.ultimoPara("rechazo@web.com").orElseThrow().asunto()).startsWith("Confirmá tu correo");
    }

    @Test
    void aprobarDosVecesOConElCorreoYaRegistradoNoDuplica() throws Exception {
        solicitarYConfirmar(formulario("Doble", "doble@web.com", "1990-01-01"));
        long id = idSolicitud("doble@web.com");
        aprobar(NORTE, recepcionNorte, id).andExpect(status().isCreated());
        aprobar(NORTE, recepcionNorte, id).andExpect(status().isNotFound());

        solicitarYConfirmar(formulario("Mostrador", "mientras@web.com", "1990-01-01"));
        long otra = idSolicitud("mientras@web.com");
        // Mientras esperaba en la bandeja, lo inscribieron en el mostrador.
        enGimnasio(norte, () -> usuarios.crearInvitado("mientras@web.com", "Ya inscripto"));
        aprobar(NORTE, recepcionNorte, otra).andExpect(status().isConflict());
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT estado FROM solicitud_inscripcion WHERE id = ?", String.class, otra))).isEqualTo("PENDIENTE");
    }

    @Test
    void laBandejaEsSoloDeLaRecepcionYDeCadaGimnasio() throws Exception {
        solicitarYConfirmar(formulario("Perm", "permisos@web.com", "1990-01-01"));
        long id = idSolicitud("permisos@web.com");
        mvc.perform(get("http://" + NORTE + "/api/inscripciones/solicitudes")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/inscripciones/solicitudes").cookie(alumnoNorte)).andExpect(status().isForbidden());
        aprobar(NORTE, alumnoNorte, id).andExpect(status().isForbidden());
        aprobar(SUR, recepcionNorte, id).andExpect(status().isUnauthorized()); // la sesión de Norte no vale en Sur
        // IDOR: con permiso en Sur, el id de una solicitud de Norte no existe en la base de Sur.
        aprobar(SUR, recepcionSur, id).andExpect(status().isNotFound());
        rechazar(SUR, recepcionSur, id, null).andExpect(status().isNotFound());
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT estado FROM solicitud_inscripcion WHERE id = ?", String.class, id))).isEqualTo("PENDIENTE");
    }

    @Test
    void elDesafioNoSeGuardaEnCacheYCadaUnoEsDistinto() throws Exception {
        String uno = mvc.perform(get("http://" + NORTE + "/api/inscripcion/desafio"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        String dos = mvc.perform(get("http://" + NORTE + "/api/inscripcion/desafio")).andReturn().getResponse().getContentAsString();
        assertThat(uno).isNotEqualTo(dos).contains("\"keyPrefix\":\"0000\"").contains("\"signature\"");
    }

    // ------------------------------------------------------------ utilidades

    /** El formulario con el lugar del desafío marcado como ALTCHA (lo reemplaza {@link #solicitarCon}). */
    private static String formulario(String nombre, String email, String nacimiento) {
        return """
                {"nombre":"%s","apellido":"Web",%s"celular":"1155551234","fechaNacimiento":"%s","sitioWeb":"","altcha":"ALTCHA"}
                """.formatted(nombre, email == null ? "" : "\"email\":\"" + email + "\",", nacimiento);
    }

    private ResultActions solicitar(String host, String json) throws Exception {
        return solicitarCon(host, json, json.contains("ALTCHA") ? desafioResuelto(host) : "", null);
    }

    private ResultActions solicitarCon(String host, String json, String altcha, String ip) throws Exception {
        Cookie csrf = cookieCsrf(host);
        String cuerpo = json.contains("\"altcha\"") ? json.replace("ALTCHA", altcha) : json.strip().replaceFirst("}$", ",\"altcha\":\"" + altcha + "\"}");
        String origen = ip != null ? ip : "10.0." + (IPS.incrementAndGet() / 250) + "." + (IPS.get() % 250 + 1);
        return mvc.perform(post("http://" + host + "/api/inscripcion/solicitud").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo).with(r -> {
                    r.setRemoteAddr(origen);
                    return r;
                }));
    }

    @SuppressWarnings("unchecked")
    private String desafioResuelto(String host) throws Exception {
        String desafio = mvc.perform(get("http://" + host + "/api/inscripcion/desafio")).andReturn().getResponse().getContentAsString();
        return SolucionadorAltcha.resolver(json.readValue(desafio, Map.class), json);
    }

    private void solicitarYConfirmar(String json) throws Exception {
        String email = json.replaceAll("(?s).*\"email\":\"([^\"]+)\".*", "$1");
        solicitar(NORTE, json).andExpect(status().isAccepted());
        confirmar(NORTE, token(CorreosEnMemoria.ultimoPara(email).orElseThrow())).andExpect(status().isNoContent());
    }

    private ResultActions confirmar(String host, String token) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/inscripcion/confirmar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    private String bandeja(String host, Cookie sesion) throws Exception {
        return mvc.perform(get("http://" + host + "/api/inscripciones/solicitudes").cookie(sesion))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions aprobar(String host, Cookie sesion, long id) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/inscripciones/solicitudes/" + id + "/aprobar")
                .header("X-XSRF-TOKEN", csrf.getValue()).cookie(csrf, sesion));
    }

    private ResultActions rechazar(String host, Cookie sesion, long id, String motivo) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/inscripciones/solicitudes/" + id + "/rechazar")
                .header("X-XSRF-TOKEN", csrf.getValue()).cookie(csrf, sesion).contentType(MediaType.APPLICATION_JSON)
                .content(motivo == null ? "{}" : "{\"motivo\":\"" + motivo + "\"}"));
    }

    private long idSolicitud(String email) throws Exception {
        return enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT MAX(id) FROM solicitud_inscripcion WHERE email = ?", Long.class, email));
    }

    private static String token(Correo correo) {
        Matcher m = CONFIRMAR.matcher(correo.texto());
        assertThat(m.find()).as("el correo trae el enlace de confirmación con el token en el fragmento").isTrue();
        return m.group(1);
    }

    private Cookie sesion(GimnasioActual gimnasio, String host, String email, String rol) throws Exception {
        enGimnasio(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste(email, "Personal de prueba", CLAVE);
            usuarios.asignarRol(email, rol);
            return null;
        });
        Cookie csrf = cookieCsrf(host);
        Cookie sesion = mvc.perform(post("http://" + host + "/api/sesion/ingresar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private Cookie cookieCsrf(String host) throws Exception {
        return mvc.perform(get("http://" + host + "/api/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private GimnasioActual alta(String slug, String nombre, String host) {
        ResultadoAlta resultado = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(host)));
        return new GimnasioActual(resultado.gimnasioId(), slug, nombre, ZoneId.of("UTC"));
    }

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
