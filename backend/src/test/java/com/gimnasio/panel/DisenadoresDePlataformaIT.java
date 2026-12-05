package com.gimnasio.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;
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

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.ContextoPanel;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** Paso 5D (ADR-0009 §5): diseñadores de la plataforma, por invitación, que entran solo a los gimnasios asignados. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DisenadoresDePlataformaIT extends MysqlPlataformaContenedor {

    private static final String PANEL = "admin.localhost";
    private static final String A = "dis-a.localhost";
    private static final String B = "dis-b.localhost";
    private static final String CLAVE = "clave-de-prueba";

    @Autowired MockMvc mvc;
    @Autowired ServicioSuperadmins superadmins;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual gymA;
    private GimnasioActual gymB;
    private Cookie superadmin;

    @BeforeAll
    void preparar() throws Exception {
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste("jefe@dis.com", "Jefe", CLAVE);
            return null;
        });
        gymA = alta("dis-a", A);
        gymB = alta("dis-b", B);
        superadmin = entrarAlPanel("jefe@dis.com", CLAVE);
    }

    // ------------------------------------------------------------------ camino feliz

    @Test
    void elSuperadminInvitaAUnDisenadorQueEligeSuContraseniaYEntraAlPanel() throws Exception {
        Cookie disenador = invitarYAceptar("dani@dis.com", "Dani");

        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo").cookie(disenador))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("DISENADOR"))
                .andExpect(jsonPath("$.nombre").value("Dani"));
        mvc.perform(get("http://" + PANEL + "/api/panel/disenadores").cookie(superadmin))
                .andExpect(jsonPath("$[?(@.email == 'dani@dis.com')].estado").value("ACTIVO"));
    }

    @Test
    void elDisenadorSoloVeYEntraALosGimnasiosAsignadosYAdentroSoloPuedeDisenar() throws Exception {
        Cookie disenador = invitarYAceptar("eli@dis.com", "Eli");
        long id = idDe("eli@dis.com");

        mvc.perform(get("http://" + PANEL + "/api/panel/gimnasios").cookie(disenador)).andExpect(jsonPath("$.length()").value(0));
        asignar(id, List.of(gymA.id())).andExpect(status().isNoContent());

        mvc.perform(get("http://" + PANEL + "/api/panel/gimnasios").cookie(disenador))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].slug").value("dis-a"));
        entrar(disenador, gymB.id()).andExpect(status().isNotFound()); // no asignado: como si no existiera

        String url = com.jayway.jsonpath.JsonPath.read(entrar(disenador, gymA.id()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.url");
        Cookie enA = canjear(A, url.substring(url.indexOf("#t=") + 3));

        mvc.perform(get("http://" + A + "/api/sesion/yo").cookie(enA))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("DISENADOR"))
                .andExpect(jsonPath("$.soporte").value(true))
                .andExpect(jsonPath("$.nombre").value("Diseñador/a de la plataforma"));
        guardarPagina(A, enA).andExpect(status().isNoContent());
        Cookie csrf = csrf(A);
        mvc.perform(put("http://" + A + "/api/pagina/tema").cookie(csrf, enA).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"colorPrincipal\":\"#000000\",\"colorSecundario\":\"#FFFFFF\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("http://" + A + "/api/inscripciones").cookie(enA)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + A + "/api/personal").cookie(enA)).andExpect(status().isForbidden());

        assertThat(ContextoGimnasio.ejecutarPara(gymA, () -> base.jdbc().queryForList(
                "SELECT CONCAT(actor, ' ', accion) FROM auditoria WHERE accion = 'INGRESO_DISENADOR_PLATAFORMA'", String.class)))
                .contains("disenador-plataforma:eli@dis.com INGRESO_DISENADOR_PLATAFORMA");
    }

    @Test
    void sacarleUnGimnasioLoDejaSinAcceso() throws Exception {
        Cookie disenador = invitarYAceptar("fede@dis.com", "Fede");
        long id = idDe("fede@dis.com");
        asignar(id, List.of(gymA.id(), gymB.id())).andExpect(status().isNoContent());
        asignar(id, List.of(gymB.id())).andExpect(status().isNoContent());

        mvc.perform(get("http://" + PANEL + "/api/panel/gimnasios").cookie(disenador))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].slug").value("dis-b"));
        entrar(disenador, gymA.id()).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void elDisenadorNoPuedeHacerNadaMasEnElPanel() throws Exception {
        Cookie disenador = invitarYAceptar("gabi@dis.com", "Gabi");
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        mvc.perform(get("http://" + PANEL + "/api/panel/disenadores").cookie(disenador)).andExpect(status().isForbidden());
        mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios").cookie(csrf, disenador).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(put("http://" + PANEL + "/api/panel/disenadores/" + idDe("gabi@dis.com") + "/gimnasios").cookie(csrf, disenador)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"gimnasios\":[" + gymA.id() + "]}")).andExpect(status().isForbidden());
    }

    @Test
    void unInvitadoNoPuedeEntrarHastaElegirSuContrasenia() throws Exception {
        invitar("hugo@dis.com", "Hugo").andExpect(status().isCreated());
        ingresarAlPanel("hugo@dis.com", "").andExpect(status().isUnauthorized());
        ingresarAlPanel("hugo@dis.com", "cualquier-cosa").andExpect(status().isUnauthorized());
    }

    // --------------------------------------------------------------- validaciones

    @Test
    void validacionesDeInvitarYAsignar() throws Exception {
        invitar("no-es-correo", "X").andExpect(status().isBadRequest());
        invitar("jefe@dis.com", "Otro").andExpect(status().isConflict()); // ya es una cuenta del panel
        invitar("ines@dis.com", "Ines").andExpect(status().isCreated());
        asignar(idDe("ines@dis.com"), List.of(999_999L)).andExpect(status().isBadRequest());
        asignar(999_999, List.of(gymA.id())).andExpect(status().isNotFound());
    }

    @Test
    void laInvitacionSirveUnaVezYUnaContraseniaCortaNoLaGasta() throws Exception {
        invitar("juan@dis.com", "Juan").andExpect(status().isCreated());
        String token = token("juan@dis.com");
        aceptar(token, "123").andExpect(status().isBadRequest());
        aceptar(token, "1234").andExpect(status().isNoContent());
        aceptar(token, "otra").andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ utilidades

    private Cookie invitarYAceptar(String email, String nombre) throws Exception {
        invitar(email, nombre).andExpect(status().isCreated());
        Cookie sesion = aceptar(token(email), "clave-de-" + nombre).andExpect(status().isNoContent()).andReturn().getResponse()
                .getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private ResultActions invitar(String email, String nombre) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(post("http://" + PANEL + "/api/panel/disenadores").cookie(csrf, superadmin)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"nombre\":\"" + nombre + "\"}"));
    }

    private ResultActions aceptar(String token, String clave) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(post("http://" + PANEL + "/api/panel/bienvenida/aceptar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\",\"clave\":\"" + clave + "\"}"));
    }

    private ResultActions asignar(long id, List<Long> gimnasios) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(put("http://" + PANEL + "/api/panel/disenadores/" + id + "/gimnasios").cookie(csrf, superadmin)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"gimnasios\":" + gimnasios + "}"));
    }

    private ResultActions entrar(Cookie sesion, long gimnasioId) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios/" + gimnasioId + "/entrar").cookie(csrf, sesion)
                .header("X-XSRF-TOKEN", csrf.getValue()));
    }

    private Cookie canjear(String host, String token) throws Exception {
        Cookie csrf = csrf(host);
        Cookie sesion = mvc.perform(post("http://" + host + "/api/soporte/canjear").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private ResultActions guardarPagina(String host, Cookie sesion) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(put("http://" + host + "/api/pagina/borrador").cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bloques\":[{\"tipo\":\"PORTADA\",\"visible\":true,\"titulo\":\"Por el diseñador\",\"fotos\":[]}]}"));
    }

    private long idDe(String email) throws Exception {
        String lista = mvc.perform(get("http://" + PANEL + "/api/panel/disenadores").cookie(superadmin)).andReturn().getResponse()
                .getContentAsString();
        List<Integer> ids = com.jayway.jsonpath.JsonPath.read(lista, "$[?(@.email == '" + email + "')].id");
        return ids.getFirst();
    }

    private Cookie entrarAlPanel(String email, String clave) throws Exception {
        Cookie sesion = ingresarAlPanel(email, clave).andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private ResultActions ingresarAlPanel(String email, String clave) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(post("http://" + PANEL + "/api/panel/sesion/ingresar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"clave\":\"" + clave + "\"}"));
    }

    private Cookie csrf(String host) throws Exception {
        return csrf(host, "/api/sesion/csrf");
    }

    private Cookie csrf(String host, String ruta) throws Exception {
        return mvc.perform(get("http://" + host + ruta)).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private static String token(String email) {
        String texto = CorreosEnMemoria.ultimoPara(email).orElseThrow().texto();
        Matcher enlace = Pattern.compile(Pattern.quote("http://" + PANEL + "/bienvenida#t=") + "([A-Za-z0-9_-]{43})").matcher(texto);
        assertThat(enlace.find()).as("el enlace va al dominio del panel").isTrue();
        return enlace.group(1);
    }

    private GimnasioActual alta(String slug, String host) {
        ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, "Gym " + slug, List.of(host)));
        return new GimnasioActual(alta.gimnasioId(), slug, "Gym " + slug, ZoneId.of("UTC"));
    }
}
