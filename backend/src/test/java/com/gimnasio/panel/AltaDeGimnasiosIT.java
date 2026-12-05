package com.gimnasio.panel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.ContextoPanel;
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** Paso 2B (UC-01): el superadmin crea un gimnasio desde el panel y su primer administrador elige su contraseña. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AltaDeGimnasiosIT extends MysqlPlataformaContenedor {

    private static final String PANEL = "admin.localhost";
    private static final String SUPERADMIN = "dueno@alta.com";
    private static final String CLAVE = "clave-del-dueno";

    @Autowired MockMvc mvc;
    @Autowired ServicioSuperadmins superadmins;
    @Autowired Gimnasios gimnasios;
    @Autowired BaseDelGimnasio base;
    @Autowired JdbcTemplate catalogo;

    private Cookie panel;

    @BeforeAll
    void preparar() throws Exception {
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste(SUPERADMIN, "Dueño", CLAVE);
            return null;
        });
        panel = entrarAlPanel();
    }

    // ------------------------------------------------------------------ camino feliz

    @Test
    void elSuperadminCreaUnGimnasioYSuAdministradorEligeLaContraseniaYEntra() throws Exception {
        crear(pedido("alta-uno", "Alta Uno", "alta-uno.localhost", "ana@alta-uno.com", "Ana"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("alta-uno"))
                .andExpect(jsonPath("$.url").value("http://alta-uno.localhost"))
                .andExpect(jsonPath("$.invitacionEnviada").value(true));

        // 1. Le llega el correo, con el enlace en el dominio DEL GIMNASIO y el token en el fragmento.
        Correo correo = CorreosEnMemoria.ultimoPara("ana@alta-uno.com").orElseThrow();
        assertThat(correo.asunto()).isEqualTo("Activá tu cuenta en Alta Uno");
        String token = token(correo, "alta-uno.localhost");

        // 2. Abre el enlace: la página la saluda por su nombre.
        abrir("alta-uno.localhost", token).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Ana"))
                .andExpect(jsonPath("$.email").value("ana@alta-uno.com"))
                .andExpect(jsonPath("$.gimnasio").value("Alta Uno"));

        // 3. Elige su contraseña y queda adentro, como ADMINISTRADOR (entra a las inscripciones).
        Cookie sesion = aceptar("alta-uno.localhost", token, "su-propia-clave").andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        mvc.perform(get("http://alta-uno.localhost/api/sesion/yo").cookie(sesion))
                .andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("ADMINISTRADOR"));
        mvc.perform(get("http://alta-uno.localhost/api/inscripciones").cookie(sesion)).andExpect(status().isOk());

        // 4. Y después entra con su correo y esa contraseña, como cualquiera.
        ingresarAlGimnasio("alta-uno.localhost", "ana@alta-uno.com", "su-propia-clave").andExpect(status().isNoContent());

        // El gimnasio aparece en la lista del panel, activo y con su dominio.
        mvc.perform(get("http://" + PANEL + "/api/panel/gimnasios").cookie(panel)).andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("\"slug\":\"alta-uno\"", "\"estado\":\"ACTIVO\"", "alta-uno.localhost"));
    }

    @Test
    void laInvitacionGuardaSoloElHashYQuedaAuditadoQuienCreoElGimnasio() throws Exception {
        crear(pedido("alta-audit", "Alta Audit", "alta-audit.localhost", "beto@alta.com", "Beto")).andExpect(status().isCreated());
        String token = token(CorreosEnMemoria.ultimoPara("beto@alta.com").orElseThrow(), "alta-audit.localhost");

        Map<String, Object> fila = enGimnasio("alta-audit", () -> base.jdbc().queryForMap("""
                SELECT u.estado, u.hash_clave, i.hash_token FROM usuario u JOIN invitacion_personal i ON i.usuario_id = u.id
                WHERE u.email = 'beto@alta.com'"""));
        assertThat(fila.get("estado")).isEqualTo("INVITADO");
        assertThat(fila.get("hash_clave")).as("nadie eligió una contraseña por él").isNull();
        assertThat(fila.get("hash_token")).as("en la base, el SHA-256 del token y no el token").isNotEqualTo(token);

        List<String> acciones = enGimnasio("alta-audit", () -> base.jdbc().queryForList(
                "SELECT CONCAT(actor, ' ', accion) FROM auditoria ORDER BY id", String.class));
        assertThat(acciones).contains("superadmin:" + SUPERADMIN + " GIMNASIO_CREADO",
                "superadmin:" + SUPERADMIN + " ADMINISTRADOR_INVITADO");
    }

    // --------------------------------------------------------------- validaciones

    @Test
    void conDatosInvalidosResponde400ConTodosLosErroresYNoCreaNada() throws Exception {
        crear(pedido("Mal Slug", "", "", "no-es-un-correo", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.length()").value(5));
        assertThat(gimnasios.existe("Mal Slug")).isFalse();
    }

    @Test
    void unSlugQueYaExisteResponde409() throws Exception {
        crear(pedido("alta-dup", "Alta Dup", "alta-dup.localhost", "a@dup.com", "A")).andExpect(status().isCreated());
        crear(pedido("alta-dup", "Otro", "otro-dup.localhost", "b@dup.com", "B"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("slug:")));
    }

    @Test
    void unDominioDeOtroGimnasioResponde400YNoDejaUnGimnasioAMedias() throws Exception {
        crear(pedido("alta-dueno", "Dueño", "alta-compartido.localhost", "a@comp.com", "A")).andExpect(status().isCreated());
        crear(pedido("alta-ladron", "Ladrón", "alta-compartido.localhost", "b@comp.com", "B"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("dominio:")));
        assertThat(gimnasios.existe("alta-ladron")).isFalse();
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void sinSesionDelPanelNoSePuedeListarNiCrear() throws Exception {
        mvc.perform(get("http://" + PANEL + "/api/panel/gimnasios")).andExpect(status().isUnauthorized());
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pedido("alta-anon", "Anon", "alta-anon.localhost", "x@anon.com", "X")))
                .andExpect(status().isUnauthorized());
        assertThat(gimnasios.existe("alta-anon")).isFalse();
    }

    @Test
    void sinTokenCsrfNoSePuedeCrear() throws Exception {
        mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios").cookie(panel).contentType(MediaType.APPLICATION_JSON)
                        .content(pedido("alta-csrf", "Csrf", "alta-csrf.localhost", "x@csrf.com", "X")))
                .andExpect(status().isForbidden());
        assertThat(gimnasios.existe("alta-csrf")).isFalse();
    }

    // ------------------------------------------------------------- la invitación

    @Test
    void unaContraseniaCortaResponde400SinGastarLaInvitacion() throws Exception {
        String token = invitarEn("alta-corta", "carla@alta.com");
        aceptar("alta-corta.localhost", token, "123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("clave:")));
        aceptar("alta-corta.localhost", token, "1234").andExpect(status().isNoContent());
    }

    @Test
    void laInvitacionSirveUnaSolaVez() throws Exception {
        String token = invitarEn("alta-unavez", "dani@alta.com");
        aceptar("alta-unavez.localhost", token, "primera-clave").andExpect(status().isNoContent());
        aceptar("alta-unavez.localhost", token, "segunda-clave").andExpect(status().isNotFound());
        abrir("alta-unavez.localhost", token).andExpect(status().isNotFound());
        ingresarAlGimnasio("alta-unavez.localhost", "dani@alta.com", "segunda-clave").andExpect(status().isUnauthorized());
    }

    @Test
    void unaInvitacionVencidaNoSirve() throws Exception {
        String token = invitarEn("alta-vencida", "eli@alta.com");
        enGimnasio("alta-vencida", () -> base.jdbc().update("UPDATE invitacion_personal SET expira_ms = 0"));
        abrir("alta-vencida.localhost", token).andExpect(status().isNotFound());
        aceptar("alta-vencida.localhost", token, "una-clave").andExpect(status().isNotFound());
    }

    @Test
    void unTokenInventadoOVacioNoSirve() throws Exception {
        invitarEn("alta-falso", "fede@alta.com");
        abrir("alta-falso.localhost", "token-inventado").andExpect(status().isNotFound());
        aceptar("alta-falso.localhost", "", "una-clave").andExpect(status().isNotFound());
    }

    @Test
    void laInvitacionDeUnGimnasioNoSirveEnOtro() throws Exception {
        String token = invitarEn("alta-propio", "gabi@alta.com");
        invitarEn("alta-ajeno", "otro@alta.com");
        abrir("alta-ajeno.localhost", token).andExpect(status().isNotFound());
        aceptar("alta-ajeno.localhost", token, "una-clave").andExpect(status().isNotFound());
        // En su gimnasio sigue sirviendo.
        aceptar("alta-propio.localhost", token, "una-clave").andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------------ utilidades

    private String invitarEn(String slug, String email) throws Exception {
        crear(pedido(slug, "Gym " + slug, slug + ".localhost", email, "Persona")).andExpect(status().isCreated());
        return token(CorreosEnMemoria.ultimoPara(email).orElseThrow(), slug + ".localhost");
    }

    private static String pedido(String slug, String nombre, String dominio, String email, String nombreAdmin) {
        return """
                {"slug":"%s","nombre":"%s","dominio":"%s","emailAdministrador":"%s","nombreAdministrador":"%s"}
                """.formatted(slug, nombre, dominio, email, nombreAdmin);
    }

    private ResultActions crear(String json) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios").cookie(csrf, panel)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions abrir(String host, String token) throws Exception {
        Cookie csrf = csrf(host, "/api/sesion/csrf");
        return mvc.perform(post("http://" + host + "/api/bienvenida/abrir").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    private ResultActions aceptar(String host, String token, String clave) throws Exception {
        Cookie csrf = csrf(host, "/api/sesion/csrf");
        return mvc.perform(post("http://" + host + "/api/bienvenida/aceptar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\",\"clave\":\"" + clave + "\"}"));
    }

    private ResultActions ingresarAlGimnasio(String host, String email, String clave) throws Exception {
        Cookie csrf = csrf(host, "/api/sesion/csrf");
        return mvc.perform(post("http://" + host + "/api/sesion/ingresar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"clave\":\"" + clave + "\"}"));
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

    private static String token(Correo correo, String host) {
        Matcher enlace = Pattern.compile(Pattern.quote("http://" + host + "/bienvenida#t=") + "([A-Za-z0-9_-]{43})")
                .matcher(correo.texto());
        assertThat(enlace.find()).as("el correo trae el enlace con el token en el fragmento (#t=)").isTrue();
        return enlace.group(1);
    }

    private <T> T enGimnasio(String slug, java.util.concurrent.Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasios.activoPorSlug(slug).orElseThrow(), operacion);
    }
}
