package com.gimnasio.panel;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.identidad.ServicioUsuarios;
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

/** Paso 2D (ADR-0003 §2): "Entrar a Gym X" con un pase de un solo uso canjeado en el dominio del gimnasio. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EntrarAGimnasioIT extends MysqlPlataformaContenedor {

    private static final String PANEL = "admin.localhost";
    private static final String NORTE = "entrar-norte.localhost";
    private static final String SUR = "entrar-sur.localhost";
    private static final String SUPERADMIN = "jefa@entrar.com";
    private static final String CLAVE = "clave-de-la-jefa";
    private static final Pattern ENLACE = Pattern.compile("^http://([a-z0-9.-]+)/soporte#t=([A-Za-z0-9_-]{43})$");

    @Autowired MockMvc mvc;
    @Autowired ServicioSuperadmins superadmins;
    @Autowired ServicioUsuarios usuarios;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired BaseDelGimnasio base;
    @Autowired JdbcTemplate catalogo;

    private GimnasioActual norte;
    private GimnasioActual sur;
    private Cookie panel;

    @BeforeAll
    void preparar() throws Exception {
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste(SUPERADMIN, "Jefa", CLAVE);
            return null;
        });
        norte = alta("entrar-norte", NORTE);
        sur = alta("entrar-sur", SUR);
        ContextoGimnasio.ejecutarPara(norte, () -> {
            usuarios.crearActivoSiNoExiste("admin@entrar-norte.com", "Admin", CLAVE);
            usuarios.asignarRol("admin@entrar-norte.com", "ADMINISTRADOR");
            return null;
        });
        panel = entrarAlPanel();
    }

    // ------------------------------------------------------------------ camino feliz

    @Test
    void elSuperadminEntraAlGimnasioConAccesoTotalSinCrearUnUsuarioAhi() throws Exception {
        int usuariosAntes = enGimnasio(norte, () -> base.jdbc().queryForObject("SELECT COUNT(*) FROM usuario", Integer.class));
        String[] pase = pedirPase(norte);
        assertThat(pase[0]).as("el pase lleva al dominio DEL gimnasio").isEqualTo(NORTE);

        Cookie sesion = canjear(NORTE, pase[1]).andExpect(status().isNoContent()).andReturn().getResponse()
                .getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();

        mvc.perform(get("http://" + NORTE + "/api/sesion/yo").cookie(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.soporte").value(true))
                .andExpect(jsonPath("$.email").value(SUPERADMIN))
                .andExpect(jsonPath("$.gimnasio").value("entrar-norte"))
                .andExpect(jsonPath("$.roles", Matchers.containsInAnyOrder("ADMINISTRADOR", "SUPERADMIN")));
        mvc.perform(get("http://" + NORTE + "/api/inscripciones").cookie(sesion)).andExpect(status().isOk());

        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject("SELECT COUNT(*) FROM usuario", Integer.class)))
                .as("no se crea un usuario del superadmin en el gimnasio").isEqualTo(usuariosAntes);
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForList(
                "SELECT actor FROM auditoria WHERE accion = 'INGRESO_SUPERADMIN'", String.class)))
                .contains("superadmin:" + SUPERADMIN);
    }

    @Test
    void loQueHaceAdentroQuedaAuditadoComoSuperadmin() throws Exception {
        Cookie sesion = entrarComoSuperadmin(norte);
        Cookie csrf = csrf(NORTE, "/api/sesion/csrf");
        String cuerpo = mvc.perform(post("http://" + NORTE + "/api/inscripciones").cookie(csrf, sesion)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Por\",\"apellido\":\"Soporte\",\"celular\":\"1155551234\",\"fechaNacimiento\":\"1990-01-01\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) com.jayway.jsonpath.JsonPath.read(cuerpo, "$.id")).longValue();

        assertThat(enGimnasio(norte, () -> base.jdbc().queryForList(
                "SELECT actor FROM auditoria WHERE recurso = 'inscripcion' AND recurso_id = ?", String.class, id)))
                .containsExactly("superadmin:" + SUPERADMIN);
    }

    // ------------------------------------------------------------------- el pase

    @Test
    void elPaseSirveUnaSolaVez() throws Exception {
        String[] pase = pedirPase(norte);
        canjear(NORTE, pase[1]).andExpect(status().isNoContent());
        canjear(NORTE, pase[1]).andExpect(status().isNotFound());
    }

    @Test
    void unPaseVencidoNoSirve() throws Exception {
        String[] pase = pedirPase(norte);
        catalogo.update("UPDATE acceso_superadmin SET expira_ms = 0 WHERE usado_ms IS NULL");
        canjear(NORTE, pase[1]).andExpect(status().isNotFound());
    }

    @Test
    void elPaseDeUnGimnasioNoSirveEnOtroNiSeGasta() throws Exception {
        String[] paseNorte = pedirPase(norte);
        canjear(SUR, paseNorte[1]).andExpect(status().isNotFound());
        // No se gastó: en su gimnasio sigue sirviendo.
        canjear(NORTE, paseNorte[1]).andExpect(status().isNoContent());
    }

    @Test
    void enElCatalogoSeGuardaSoloElHashDelPase() throws Exception {
        String[] pase = pedirPase(sur);
        assertThat(catalogo.queryForObject("SELECT COUNT(*) FROM acceso_superadmin WHERE hash_token = ?", Integer.class, pase[1]))
                .isZero();
    }

    @Test
    void unPaseInventadoOVacioNoSirve() throws Exception {
        canjear(NORTE, "pase-inventado").andExpect(status().isNotFound());
        canjear(NORTE, "").andExpect(status().isNotFound());
    }

    @Test
    void laSesionDeSoporteDeUnGimnasioNoSirveEnOtro() throws Exception {
        Cookie enNorte = entrarComoSuperadmin(norte);
        mvc.perform(get("http://" + SUR + "/api/sesion/yo").cookie(enNorte)).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo").cookie(enNorte)).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void sinSesionDelPanelNoSeEmitenPases() throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios/" + norte.id() + "/entrar").cookie(csrf)
                .header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isUnauthorized());
    }

    @Test
    void elAdministradorDeUnGimnasioNoPuedePedirPases() throws Exception {
        Cookie csrfGym = csrf(NORTE, "/api/sesion/csrf");
        Cookie admin = mvc.perform(post("http://" + NORTE + "/api/sesion/ingresar").cookie(csrfGym)
                        .header("X-XSRF-TOKEN", csrfGym.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@entrar-norte.com\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        Cookie csrf = csrf(NORTE, "/api/sesion/csrf");
        mvc.perform(post("http://" + NORTE + "/api/panel/gimnasios/" + sur.id() + "/entrar").cookie(csrf, admin)
                .header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isForbidden());
    }

    @Test
    void unGimnasioQueNoExisteResponde404() throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios/999999/entrar").cookie(csrf, panel)
                .header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ utilidades

    /** Pide el pase desde el panel. Devuelve {dominio, token}. */
    private String[] pedirPase(GimnasioActual gimnasio) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        String cuerpo = mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios/" + gimnasio.id() + "/entrar")
                        .cookie(csrf, panel).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Matcher enlace = ENLACE.matcher((String) com.jayway.jsonpath.JsonPath.read(cuerpo, "$.url"));
        assertThat(enlace.matches()).as("la dirección lleva al dominio del gimnasio con el pase en el fragmento").isTrue();
        return new String[] {enlace.group(1), enlace.group(2)};
    }

    private Cookie entrarComoSuperadmin(GimnasioActual gimnasio) throws Exception {
        String[] pase = pedirPase(gimnasio);
        return canjear(pase[0], pase[1]).andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
    }

    private ResultActions canjear(String host, String token) throws Exception {
        Cookie csrf = csrf(host, "/api/sesion/csrf");
        return mvc.perform(post("http://" + host + "/api/soporte/canjear").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    private Cookie entrarAlPanel() throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        Cookie sesion = mvc.perform(post("http://" + PANEL + "/api/panel/sesion/ingresar").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + SUPERADMIN + "\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private Cookie csrf(String host, String ruta) throws Exception {
        return mvc.perform(get("http://" + host + ruta)).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private GimnasioActual alta(String slug, String host) {
        ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, "Gym " + slug, List.of(host)));
        return new GimnasioActual(alta.gimnasioId(), slug, "Gym " + slug, ZoneId.of("UTC"));
    }

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
