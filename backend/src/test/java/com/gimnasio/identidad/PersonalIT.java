package com.gimnasio.identidad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.hamcrest.Matchers;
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

/** Paso 3: el administrador invita al personal (recepción, profesores…), que elige su contraseña. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PersonalIT extends MysqlPlataformaContenedor {

    private static final String NORTE = "pers-norte.localhost";
    private static final String SUR = "pers-sur.localhost";
    private static final String CLAVE = "clave-de-prueba";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired ServicioRoles roles;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual norte;
    private GimnasioActual sur;
    private Cookie adminNorte;
    private Cookie recepcionNorte;
    private Cookie alumnoNorte;
    private Cookie adminSur;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("pers-norte", NORTE);
        sur = alta("pers-sur", SUR);
        adminNorte = sesion(norte, NORTE, "admin@pers-norte.com", "ADMINISTRADOR");
        recepcionNorte = sesion(norte, NORTE, "recepcion@pers-norte.com", "RECEPCION");
        alumnoNorte = sesion(norte, NORTE, "alumno@pers-norte.com", "ALUMNO");
        adminSur = sesion(sur, SUR, "admin@pers-sur.com", "ADMINISTRADOR");
    }

    // ------------------------------------------------------------------ camino feliz

    @Test
    void elAdministradorInvitaAUnaRecepcionistaQueEligeSuContraseniaYEntraConSuRol() throws Exception {
        invitar(NORTE, adminNorte, "rita@pers.com", "Rita", "RECEPCION").andExpect(status().isCreated());

        Correo correo = CorreosEnMemoria.ultimoPara("rita@pers.com").orElseThrow();
        assertThat(correo.asunto()).isEqualTo("Activá tu cuenta en Gym pers-norte");
        assertThat(correo.texto()).contains("como \"Recepción / caja\"");
        listar(NORTE, adminNorte).andExpect(jsonPath("$.miembros[?(@.email == 'rita@pers.com')].invitacion").value("PENDIENTE"));

        Cookie rita = aceptar(NORTE, token(correo, NORTE), "clave-de-rita").andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("__Host-SESION");

        mvc.perform(get("http://" + NORTE + "/api/sesion/yo").cookie(rita)).andExpect(jsonPath("$.roles[0]").value("RECEPCION"));
        mvc.perform(get("http://" + NORTE + "/api/inscripciones").cookie(rita)).andExpect(status().isOk());
        mvc.perform(get("http://" + NORTE + "/api/personal").cookie(rita)).andExpect(status().isForbidden());
        listar(NORTE, adminNorte).andExpect(jsonPath("$.miembros[?(@.email == 'rita@pers.com')].invitacion").value("ACEPTADA"));
    }

    @Test
    void laListaTraeAlPersonalConSusRolesYLosRolesInvitablesSinAlumno() throws Exception {
        listar(NORTE, adminNorte)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.miembros[?(@.email == 'admin@pers-norte.com')].roles[0]").value("ADMINISTRADOR"))
                .andExpect(jsonPath("$.miembros[?(@.email == 'alumno@pers-norte.com')]").isEmpty())
                .andExpect(jsonPath("$.roles[*].codigo", Matchers.hasItems("ADMINISTRADOR", "RECEPCION", "PROFESOR")))
                .andExpect(jsonPath("$.roles[*].codigo", Matchers.not(Matchers.hasItem("ALUMNO"))));
    }

    @Test
    void unRolNuevoCreadoPorElSuperadminYaSePuedeInvitarSinProgramarNada() throws Exception {
        ContextoGimnasio.ejecutarPara(norte, () -> {
            if (!roles.existe("NUTRICIONISTA")) {
                roles.crear("NUTRICIONISTA", "Nutricionista");
            }
            return null;
        });
        invitar(NORTE, adminNorte, "nina@pers.com", "Nina", "NUTRICIONISTA").andExpect(status().isCreated());
        assertThat(CorreosEnMemoria.ultimoPara("nina@pers.com").orElseThrow().texto()).contains("como \"Nutricionista\"");
    }

    // --------------------------------------------------------------- validaciones

    @Test
    void noSePuedeInvitarComoAlumnoNiConUnRolQueNoExiste() throws Exception {
        invitar(NORTE, adminNorte, "x@pers.com", "X", "ALUMNO").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.startsWith("rol:")));
        invitar(NORTE, adminNorte, "y@pers.com", "Y", "INVENTADO").andExpect(status().isBadRequest());
        assertThat(enGimnasio(norte, () -> usuarios.idDe("x@pers.com"))).isEmpty();
    }

    @Test
    void conDatosInvalidosResponde400ConTodosLosErrores() throws Exception {
        invitar(NORTE, adminNorte, "no-es-correo", "", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.length()").value(3));
    }

    @Test
    void unCorreoQueYaTieneCuentaResponde409() throws Exception {
        invitar(NORTE, adminNorte, "recepcion@pers-norte.com", "Otra", "PROFESOR").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.startsWith("email:")));
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void soloElAdministradorVeEInvitaAlPersonal() throws Exception {
        listar(NORTE, recepcionNorte).andExpect(status().isForbidden());
        listar(NORTE, alumnoNorte).andExpect(status().isForbidden());
        invitar(NORTE, recepcionNorte, "z@pers.com", "Z", "RECEPCION").andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/personal")).andExpect(status().isUnauthorized());
    }

    @Test
    void elAdministradorDeOtroGimnasioNoVeNiReenviaAlPersonalAjeno() throws Exception {
        invitar(NORTE, adminNorte, "solo-norte@pers.com", "Solo Norte", "PROFESOR").andExpect(status().isCreated());
        long id = enGimnasio(norte, () -> usuarios.idDe("solo-norte@pers.com").orElseThrow());

        String listaSur = listar(SUR, adminSur).andReturn().getResponse().getContentAsString();
        assertThat(listaSur).doesNotContain("solo-norte@pers.com");
        int correosAntes = CorreosEnMemoria.para("solo-norte@pers.com").size();
        reenviar(SUR, adminSur, id);
        assertThat(CorreosEnMemoria.para("solo-norte@pers.com")).as("nunca le reenvía a alguien de otro gimnasio")
                .hasSize(correosAntes);
    }

    // ------------------------------------------------------------------ reenviar

    @Test
    void reenviarEsperaUnMinutoYDespuesMandaUnEnlaceNuevoQueAnulaElAnterior() throws Exception {
        invitar(NORTE, adminNorte, "pablo@pers.com", "Pablo", "PROFESOR").andExpect(status().isCreated());
        long id = enGimnasio(norte, () -> usuarios.idDe("pablo@pers.com").orElseThrow());
        String viejo = token(CorreosEnMemoria.ultimoPara("pablo@pers.com").orElseThrow(), NORTE);

        reenviar(NORTE, adminNorte, id).andExpect(status().isTooManyRequests());

        enGimnasio(norte, () -> base.jdbc().update(
                "UPDATE invitacion_personal SET creada_ms = creada_ms - 120000 WHERE usuario_id = ?", id));
        reenviar(NORTE, adminNorte, id).andExpect(status().isNoContent());
        String nuevo = token(CorreosEnMemoria.ultimoPara("pablo@pers.com").orElseThrow(), NORTE);

        assertThat(nuevo).isNotEqualTo(viejo);
        aceptar(NORTE, viejo, "una-clave").andExpect(status().isNotFound());
        aceptar(NORTE, nuevo, "una-clave").andExpect(status().isNoContent());
    }

    @Test
    void unaInvitacionVencidaApareceComoVencidaYSePuedeReenviar() throws Exception {
        invitar(NORTE, adminNorte, "vera@pers.com", "Vera", "RECEPCION").andExpect(status().isCreated());
        long id = enGimnasio(norte, () -> usuarios.idDe("vera@pers.com").orElseThrow());
        enGimnasio(norte, () -> base.jdbc().update(
                "UPDATE invitacion_personal SET expira_ms = 0, creada_ms = 0 WHERE usuario_id = ?", id));

        listar(NORTE, adminNorte).andExpect(jsonPath("$.miembros[?(@.email == 'vera@pers.com')].invitacion").value("VENCIDA"));
        reenviar(NORTE, adminNorte, id).andExpect(status().isNoContent());
        listar(NORTE, adminNorte).andExpect(jsonPath("$.miembros[?(@.email == 'vera@pers.com')].invitacion").value("PENDIENTE"));
    }

    @Test
    void noSeReenviaAQuienYaAceptoNiAAlguienQueNoEsDelPersonal() throws Exception {
        long admin = enGimnasio(norte, () -> usuarios.idDe("admin@pers-norte.com").orElseThrow());
        long alumno = enGimnasio(norte, () -> usuarios.idDe("alumno@pers-norte.com").orElseThrow());
        reenviar(NORTE, adminNorte, admin).andExpect(status().isConflict());
        reenviar(NORTE, adminNorte, alumno).andExpect(status().isNotFound());
        reenviar(NORTE, adminNorte, 999_999).andExpect(status().isNotFound());
    }

    @Test
    void laInvitacionQuedaAuditadaConQuienLaHizo() throws Exception {
        invitar(NORTE, adminNorte, "audi@pers.com", "Audi", "PROFESOR").andExpect(status().isCreated());
        long admin = enGimnasio(norte, () -> usuarios.idDe("admin@pers-norte.com").orElseThrow());
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForList(
                "SELECT CONCAT(actor, ' ', accion, ' ', detalle) FROM auditoria WHERE accion = 'PERSONAL_INVITADO'", String.class)))
                .contains("usuario:" + admin + " PERSONAL_INVITADO PROFESOR");
    }

    // ------------------------------------------------------------------ utilidades

    private ResultActions listar(String host, Cookie sesion) throws Exception {
        return mvc.perform(get("http://" + host + "/api/personal").cookie(sesion));
    }

    private ResultActions invitar(String host, Cookie sesion, String email, String nombre, String rol) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(post("http://" + host + "/api/personal/invitar").cookie(csrf, sesion)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"nombre\":\"%s\",\"rol\":\"%s\"}".formatted(email, nombre, rol)));
    }

    private ResultActions reenviar(String host, Cookie sesion, long id) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(post("http://" + host + "/api/personal/" + id + "/reenviar").cookie(csrf, sesion)
                .header("X-XSRF-TOKEN", csrf.getValue()));
    }

    private ResultActions aceptar(String host, String token, String clave) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(post("http://" + host + "/api/bienvenida/aceptar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\",\"clave\":\"" + clave + "\"}"));
    }

    private Cookie sesion(GimnasioActual gimnasio, String host, String email, String rol) throws Exception {
        enGimnasio(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste(email, "Persona", CLAVE);
            usuarios.asignarRol(email, rol);
            return null;
        });
        Cookie csrf = csrf(host);
        Cookie sesion = mvc.perform(post("http://" + host + "/api/sesion/ingresar").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private Cookie csrf(String host) throws Exception {
        return mvc.perform(get("http://" + host + "/api/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private static String token(Correo correo, String host) {
        Matcher enlace = Pattern.compile(Pattern.quote("http://" + host + "/bienvenida#t=") + "([A-Za-z0-9_-]{43})")
                .matcher(correo.texto());
        assertThat(enlace.find()).isTrue();
        return enlace.group(1);
    }

    private GimnasioActual alta(String slug, String host) {
        ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, "Gym " + slug, List.of(host)));
        return new GimnasioActual(alta.gimnasioId(), slug, "Gym " + slug, ZoneId.of("UTC"));
    }

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
