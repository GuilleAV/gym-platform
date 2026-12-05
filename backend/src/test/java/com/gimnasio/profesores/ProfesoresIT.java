package com.gimnasio.profesores;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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

/** ADR-0013: postulación de profesores desde la web y ficha del profesor, de punta a punta con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProfesoresIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "pro-norte.localhost";
    private static final String SUR = "pro-sur.localhost";
    private static final Pattern CONFIRMAR = Pattern.compile("http://pro-norte\\.localhost/postulacion/confirmar#t=([A-Za-z0-9_-]{43})");
    private static final AtomicInteger IPS = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired JsonMapper json;

    private GimnasioActual norte;
    private Cookie admin;
    private Cookie recepcion;
    private Cookie profesorViejo;
    private Cookie adminSur;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("pro-norte", "Pro Norte", NORTE);
        GimnasioActual sur = alta("pro-sur", "Pro Sur", SUR);
        admin = sesion(norte, NORTE, "admin@pro.com", "ADMINISTRADOR");
        recepcion = sesion(norte, NORTE, "recepcion@pro.com", "RECEPCION");
        profesorViejo = sesion(norte, NORTE, "viejo@pro.com", "PROFESOR");
        adminSur = sesion(sur, SUR, "admin@pro.com", "ADMINISTRADOR");
    }

    @Test
    void postulacionConfirmacionYAprobacionTerminanEnLaInvitacionYLaFicha() throws Exception {
        postular(formulario("Marta", "marta@web.com")).andExpect(status().isAccepted());
        // Antes de confirmar el correo, no está en la bandeja.
        assertThat(bandeja()).doesNotContain("marta@web.com");

        confirmar(token("marta@web.com")).andExpect(status().isNoContent());
        assertThat(bandeja()).contains("marta@web.com").contains("Profesorado de Educación Física");
        long id = idPostulacion("marta@web.com");

        // La recepción no decide contrataciones.
        enviar(post("http://" + NORTE + "/api/profesores/postulaciones/" + id + "/aprobar"), recepcion, "{}")
                .andExpect(status().isForbidden());
        enviar(post("http://" + NORTE + "/api/profesores/postulaciones/" + id + "/aprobar"), admin, "{}")
                .andExpect(status().isCreated());
        // Aprobar dos veces no manda otra invitación.
        enviar(post("http://" + NORTE + "/api/profesores/postulaciones/" + id + "/aprobar"), admin, "{}")
                .andExpect(status().isNotFound());

        Correo invitacion = CorreosEnMemoria.ultimoPara("marta@web.com").orElseThrow();
        assertThat(invitacion.asunto()).isEqualTo("Activá tu cuenta en Pro Norte");
        assertThat(CorreosEnMemoria.para("marta@web.com")).hasSize(2); // confirmar + invitación
        assertThat(en(() -> usuarios.rolesDe("marta@web.com"))).containsExactly("PROFESOR");

        long usuario = en(() -> usuarios.idDe("marta@web.com").orElseThrow());
        mvc.perform(get("http://" + NORTE + "/api/profesores/" + usuario).cookie(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Marta Web"))
                .andExpect(jsonPath("$.especialidades").value("Musculación, funcional"))
                .andExpect(jsonPath("$.estadoCuenta").value("PENDIENTE"))
                .andExpect(jsonPath("$.visibleEnWeb").value(false))
                .andExpect(jsonPath("$.tieneFicha").value(true));
    }

    @Test
    void laRespuestaEsLaMismaExistaONoElCorreoYElRechazoEsGenerico() throws Exception {
        // Un correo que ya tiene cuenta (la recepcionista): misma respuesta, otro correo.
        postular(formulario("Rocío", "recepcion@pro.com")).andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.ultimoPara("recepcion@pro.com").orElseThrow().asunto()).isEqualTo("Tu postulación en Pro Norte");
        assertThat(en(() -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM postulacion_profesor WHERE email = 'recepcion@pro.com'", Integer.class))).isZero();

        postular(formulario("Lalo", "lalo@web.com")).andExpect(status().isAccepted());
        confirmar(token("lalo@web.com")).andExpect(status().isNoContent());
        long id = idPostulacion("lalo@web.com");
        enviar(post("http://" + NORTE + "/api/profesores/postulaciones/" + id + "/rechazar"), admin, "{\"motivo\":\"Sin experiencia\"}")
                .andExpect(status().isNoContent());
        Correo rechazo = CorreosEnMemoria.ultimoPara("lalo@web.com").orElseThrow();
        assertThat(rechazo.texto()).doesNotContain("Sin experiencia");
        assertThat(en(() -> usuarios.idDe("lalo@web.com"))).isEmpty();
    }

    @Test
    void validaElFormularioYExigeElDesafioAntirrobots() throws Exception {
        String errores = postular("""
                {"nombre":"","apellido":"Web","email":"malo","celular":"12","formacion":"","especialidades":"x","sitioWeb":"","altcha":"ALTCHA"}
                """).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(errores).contains("nombre").contains("email").contains("celular").contains("formacion");
        postularCon(formulario("Sin", "sin-desafio@web.com"), "")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("altcha:")));
        // Campo trampa: se responde igual y no se hace nada.
        postular(formulario("Robot", "robot@web.com").replace("\"sitioWeb\":\"\"", "\"sitioWeb\":\"http://spam\""))
                .andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.para("sin-desafio@web.com")).isEmpty();
        assertThat(CorreosEnMemoria.para("robot@web.com")).isEmpty();
    }

    @Test
    void elAdministradorVeATodosLosProfesoresYElProfesorEditaSoloSuFicha() throws Exception {
        long viejo = en(() -> usuarios.idDe("viejo@pro.com").orElseThrow());
        // El invitado desde "Personal" aparece aunque no tenga ficha.
        mvc.perform(get("http://" + NORTE + "/api/profesores").cookie(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.usuarioId == " + viejo + ")].tieneFicha").value(false));

        enviar(put("http://" + NORTE + "/api/mi-perfil-profesor"), profesorViejo,
                "{\"celular\":\"1155550000\",\"especialidades\":\"Pilates\",\"presentacion\":\"Hola, soy Juan\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/mi-perfil-profesor").cookie(profesorViejo))
                .andExpect(jsonPath("$.especialidades").value("Pilates")).andExpect(jsonPath("$.tieneFicha").value(true));
        enviar(put("http://" + NORTE + "/api/mi-perfil-profesor"), profesorViejo, "{\"celular\":\"abc\"}")
                .andExpect(status().isBadRequest());

        // Solo el administrador lo muestra en la web.
        enviar(put("http://" + NORTE + "/api/profesores/" + viejo + "/visible"), profesorViejo, "{\"visible\":true}")
                .andExpect(status().isForbidden());
        enviar(put("http://" + NORTE + "/api/profesores/" + viejo + "/visible"), admin, "{\"visible\":true}")
                .andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/profesores/" + viejo).cookie(admin))
                .andExpect(jsonPath("$.visibleEnWeb").value(true)).andExpect(jsonPath("$.presentacion").value("Hola, soy Juan"));

        // Una cuenta que no es de profesor (la recepcionista) no tiene ficha.
        long recepcionista = en(() -> usuarios.idDe("recepcion@pro.com").orElseThrow());
        mvc.perform(get("http://" + NORTE + "/api/profesores/" + recepcionista).cookie(admin)).andExpect(status().isNotFound());
        enviar(put("http://" + NORTE + "/api/profesores/" + recepcionista), admin, "{}").andExpect(status().isNotFound());
    }

    @Test
    void permisosYCadaGimnasioVeLoSuyo() throws Exception {
        long viejo = en(() -> usuarios.idDe("viejo@pro.com").orElseThrow());
        mvc.perform(get("http://" + NORTE + "/api/profesores")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/profesores").cookie(recepcion)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/profesores").cookie(profesorViejo)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/mi-perfil-profesor").cookie(admin)).andExpect(status().isForbidden());
        // Otro gimnasio: la cookie de Norte no sirve en Sur, y el id de Norte no existe en la base de Sur.
        mvc.perform(get("http://" + SUR + "/api/profesores/" + viejo).cookie(admin)).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + SUR + "/api/profesores/" + viejo).cookie(adminSur)).andExpect(status().isNotFound());
        // Un enlace de confirmación de Norte no sirve en Sur.
        postular(formulario("Cruz", "cruz@web.com")).andExpect(status().isAccepted());
        Cookie csrf = cookieCsrf(SUR);
        mvc.perform(post("http://" + SUR + "/api/postulacion/confirmar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token("cruz@web.com") + "\"}"))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ utilidades

    private static String formulario(String nombre, String email) {
        return """
                {"nombre":"%s","apellido":"Web","email":"%s","celular":"1155551234",
                 "formacion":"Profesorado de Educación Física","especialidades":"Musculación, funcional",
                 "presentacion":"Me gusta enseñar","sitioWeb":"","altcha":"ALTCHA"}
                """.formatted(nombre, email);
    }

    private ResultActions postular(String cuerpo) throws Exception {
        return postularCon(cuerpo, desafioResuelto());
    }

    private ResultActions postularCon(String cuerpo, String altcha) throws Exception {
        Cookie csrf = cookieCsrf(NORTE);
        String origen = "10.1." + (IPS.incrementAndGet() / 250) + "." + (IPS.get() % 250 + 1);
        return mvc.perform(post("http://" + NORTE + "/api/postulacion").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo.replace("ALTCHA", altcha)).with(r -> {
                    r.setRemoteAddr(origen);
                    return r;
                }));
    }

    @SuppressWarnings("unchecked")
    private String desafioResuelto() throws Exception {
        String desafio = mvc.perform(get("http://" + NORTE + "/api/inscripcion/desafio")).andReturn().getResponse().getContentAsString();
        return SolucionadorAltcha.resolver(json.readValue(desafio, Map.class), json);
    }

    private String token(String email) {
        Matcher m = CONFIRMAR.matcher(CorreosEnMemoria.ultimoPara(email).orElseThrow().texto());
        assertThat(m.find()).as("el correo trae el enlace para confirmar").isTrue();
        return m.group(1);
    }

    private ResultActions confirmar(String token) throws Exception {
        Cookie csrf = cookieCsrf(NORTE);
        return mvc.perform(post("http://" + NORTE + "/api/postulacion/confirmar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    private String bandeja() throws Exception {
        return mvc.perform(get("http://" + NORTE + "/api/profesores/postulaciones").cookie(admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private long idPostulacion(String email) throws Exception {
        return en(() -> base.jdbc().queryForObject("SELECT MAX(id) FROM postulacion_profesor WHERE email = ?", Long.class, email));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, Cookie sesion, String cuerpo) throws Exception {
        String host = pedido.buildRequest(new org.springframework.mock.web.MockServletContext()).getServerName();
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(pedido.cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private Cookie sesion(GimnasioActual gimnasio, String host, String email, String rol) throws Exception {
        ContextoGimnasio.ejecutarPara(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste(email, "Persona de prueba", CLAVE);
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

    private <T> T en(Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(norte, operacion);
    }
}
