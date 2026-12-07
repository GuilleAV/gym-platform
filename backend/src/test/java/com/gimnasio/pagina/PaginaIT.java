package com.gimnasio.pagina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.multimedia.ProcesadorDeMedia;
import com.gimnasio.multimedia.imagen.ImagenesDePrueba;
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

/** Paso 5A (ADR-0009): borrador, publicar, historial, tema y permisos de la página pública. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PaginaIT extends MysqlPlataformaContenedor {

    private static final String NORTE = "pag-norte.localhost";
    private static final String SUR = "pag-sur.localhost";
    private static final String PANEL = "admin.localhost";
    private static final String CLAVE = "clave-de-prueba";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired ServicioSuperadmins superadmins;
    @Autowired ProcesadorDeMedia procesador;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual norte;
    private GimnasioActual sur;
    private Cookie disenador;
    private Cookie admin;
    private Cookie disenadorSur;
    private Cookie superadmin;
    private String foto;
    private String fotoPrivada;
    private String fotoDeSur;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("pag-norte", NORTE);
        sur = alta("pag-sur", SUR);
        disenador = sesion(norte, NORTE, "disenio@pag.com", "DISENADOR");
        admin = sesion(norte, NORTE, "admin@pag.com", "ADMINISTRADOR");
        disenadorSur = sesion(sur, SUR, "disenio@pag-sur.com", "DISENADOR");
        foto = subirFoto(norte, NORTE, disenador, "PUBLICA");
        fotoPrivada = subirFoto(norte, NORTE, disenador, "PRIVADA");
        fotoDeSur = subirFoto(sur, SUR, disenadorSur, "PUBLICA");
        superadmin = superadminEn(norte, NORTE);
    }

    // ------------------------------------------------------------------ camino feliz

    @Test
    void sinPublicarLaPaginaPublicaDiceQueNoHayNadaYElBorradorTraeUnaPortadaInicial() throws Exception {
        GimnasioActual nuevo = alta("pag-vacio", "pag-vacio.localhost");
        Cookie d = sesion(nuevo, "pag-vacio.localhost", "d@vacio.com", "DISENADOR");

        mvc.perform(get("http://pag-vacio.localhost/api/pagina"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicada").value(false))
                .andExpect(jsonPath("$.bloques").isEmpty())
                .andExpect(jsonPath("$.gimnasio").value("Gym pag-vacio"))
                .andExpect(jsonPath("$.tema.colorPrincipal").value("#1D4ED8"));
        mvc.perform(get("http://pag-vacio.localhost/api/pagina/borrador").cookie(d))
                .andExpect(jsonPath("$.contenido.bloques[0].tipo").value("PORTADA"))
                .andExpect(jsonPath("$.contenido.bloques[0].titulo").value("Gym pag-vacio"))
                .andExpect(jsonPath("$.cambiosSinPublicar").value(false));
    }

    @Test
    void elDisenadorGuardaElBorradorPublicaYElPublicoVeSoloLosBloquesPrendidos() throws Exception {
        guardar(NORTE, disenador, contenido(
                portada("Gym Norte"),
                "{\"tipo\":\"GALERIA\",\"visible\":true,\"fotos\":[\"" + foto + "\"]}",
                "{\"tipo\":\"HORARIOS\",\"visible\":false,\"filas\":[{\"dias\":\"Lunes\",\"horario\":\"8 a 22\"}]}"))
                .andExpect(status().isNoContent());

        // Hasta publicar, el público no ve el cambio.
        String antes = mvc.perform(get("http://" + NORTE + "/api/pagina")).andReturn().getResponse().getContentAsString();
        assertThat(antes).doesNotContain("GALERIA");

        publicar(NORTE, disenador).andExpect(status().isNoContent());

        mvc.perform(get("http://" + NORTE + "/api/pagina"))
                .andExpect(jsonPath("$.publicada").value(true))
                .andExpect(jsonPath("$.bloques.length()").value(2))
                .andExpect(jsonPath("$.bloques[1].tipo").value("GALERIA"))
                .andExpect(jsonPath("$.bloques[1].fotos[0]").value(foto));
        publicar(NORTE, disenador).andExpect(status().isConflict()); // sin cambios nuevos, no hay nada que publicar
    }

    @Test
    void elHistorialPermiteVolverAUnaVersionAnterior() throws Exception {
        GimnasioActual g = alta("pag-hist", "pag-hist.localhost");
        Cookie d = sesion(g, "pag-hist.localhost", "d@hist.com", "DISENADOR");
        guardar("pag-hist.localhost", d, contenido(portada("Versión uno"))).andExpect(status().isNoContent());
        publicar("pag-hist.localhost", d).andExpect(status().isNoContent());
        guardar("pag-hist.localhost", d, contenido(portada("Versión dos"))).andExpect(status().isNoContent());
        publicar("pag-hist.localhost", d).andExpect(status().isNoContent());

        String versiones = mvc.perform(get("http://pag-hist.localhost/api/pagina/versiones").cookie(d))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].estado").value("PUBLICADA"))
                .andExpect(jsonPath("$[1].estado").value("ARCHIVADA"))
                .andReturn().getResponse().getContentAsString();
        int vieja = com.jayway.jsonpath.JsonPath.read(versiones, "$[1].id");

        Cookie csrf = csrf("pag-hist.localhost");
        mvc.perform(post("http://pag-hist.localhost/api/pagina/versiones/" + vieja + "/restaurar").cookie(csrf, d)
                .header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isNoContent());
        mvc.perform(get("http://pag-hist.localhost/api/pagina")).andExpect(jsonPath("$.bloques[0].titulo").value("Versión dos"));
        publicar("pag-hist.localhost", d).andExpect(status().isNoContent());
        mvc.perform(get("http://pag-hist.localhost/api/pagina")).andExpect(jsonPath("$.bloques[0].titulo").value("Versión uno"));
    }

    // ---------------------------------------------------------------- validaciones

    @Test
    void losErroresDicenQueBloqueYQueCampo() throws Exception {
        guardar(NORTE, disenador, contenido(portada(""),
                "{\"tipo\":\"CONTACTO\",\"visible\":true,\"whatsapp\":\"llamame\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores", Matchers.hasItems("bloques[0].titulo: obligatorio",
                        "bloques[1].whatsapp: solo números, con el código de país (ej. 5491155551234)")));
    }

    @Test
    void unTipoDeBloqueQueNoExisteOUnJsonRotoSeRechazan() throws Exception {
        guardar(NORTE, disenador, contenido("{\"tipo\":\"IFRAME\",\"url\":\"https://malo\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.startsWith("contenido:")));
        guardar(NORTE, disenador, "{no es json").andExpect(status().isBadRequest());
    }

    @Test
    void soloSePuedenUsarFotosPublicasListasYDeEsteGimnasio() throws Exception {
        for (String mala : List.of(fotoPrivada, fotoDeSur, "00000000-0000-0000-0000-000000000000")) {
            guardar(NORTE, disenador, contenido("{\"tipo\":\"GALERIA\",\"visible\":true,\"fotos\":[\"" + mala + "\"]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errores[0]").value(Matchers.containsString("no existe en este gimnasio")));
        }
    }

    @Test
    void unCampoDeMasSeDescartaYUnTextoConEtiquetasSeGuardaComoTexto() throws Exception {
        guardar(NORTE, disenador, contenido(
                "{\"tipo\":\"PORTADA\",\"visible\":true,\"titulo\":\"<b>Hola</b>\",\"fotos\":[],\"onclick\":\"robar()\"}"))
                .andExpect(status().isNoContent());
        String borrador = mvc.perform(get("http://" + NORTE + "/api/pagina/borrador").cookie(disenador))
                .andExpect(jsonPath("$.contenido.bloques[0].titulo").value("<b>Hola</b>"))
                .andReturn().getResponse().getContentAsString();
        assertThat(borrador).doesNotContain("onclick", "robar");
    }

    @Test
    void cadaGimnasioEligeComoPasanLasFotosDeLaPortada() throws Exception {
        guardar(NORTE, disenador, contenido("{\"tipo\":\"PORTADA\",\"visible\":true,\"titulo\":\"Norte\",\"fotos\":[],"
                + "\"movimiento\":\"AUTOMATICO\",\"efecto\":\"DESLIZAR\",\"velocidad\":\"LENTA\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/pagina/borrador").cookie(disenador))
                .andExpect(jsonPath("$.contenido.bloques[0].efecto").value("DESLIZAR"))
                .andExpect(jsonPath("$.contenido.bloques[0].velocidad").value("LENTA"));

        guardar(NORTE, disenador, contenido("{\"tipo\":\"PORTADA\",\"visible\":true,\"titulo\":\"Norte\",\"fotos\":[],"
                + "\"efecto\":\"GIRAR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value("bloques[0].efecto: FUNDIDO o DESLIZAR"));
    }

    @Test
    void unaFotoQueSeUsaEnLaPaginaNoSePuedeBorrar() throws Exception {
        String enUso = subirFoto(norte, NORTE, disenador, "PUBLICA");
        guardar(NORTE, disenador, contenido(portada("Con foto"),
                "{\"tipo\":\"GALERIA\",\"visible\":true,\"fotos\":[\"" + enUso + "\"]}")).andExpect(status().isNoContent());

        Cookie csrf = csrf(NORTE);
        mvc.perform(delete("http://" + NORTE + "/api/media/" + enUso).cookie(csrf, disenador).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.containsString("la página (Galería)")));
    }

    // ------------------------------------------------------------------- el tema

    @Test
    void soloElSuperadminCambiaColoresYLogo() throws Exception {
        String tema = "{\"logo\":\"" + foto + "\",\"colorPrincipal\":\"#112233\",\"colorSecundario\":\"#445566\"}";
        guardarTema(NORTE, disenador, tema).andExpect(status().isForbidden());
        guardarTema(NORTE, admin, tema).andExpect(status().isForbidden());
        guardarTema(NORTE, superadmin, tema).andExpect(status().isNoContent());

        mvc.perform(get("http://" + NORTE + "/api/pagina"))
                .andExpect(jsonPath("$.tema.colorPrincipal").value("#112233"))
                .andExpect(jsonPath("$.tema.logo").value(foto));
    }

    @Test
    void elModoOscuroSeGuardaYLlegaALaPaginaPublica() throws Exception {
        guardarTema(NORTE, superadmin, "{\"colorPrincipal\":\"#96F500\",\"colorSecundario\":\"#FFFFFF\",\"modo\":\"OSCURO\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/pagina")).andExpect(jsonPath("$.tema.modo").value("OSCURO"));

        // Sin "modo" (un editor viejo): vuelve a claro, nunca queda un valor inventado.
        guardarTema(NORTE, superadmin, "{\"colorPrincipal\":\"#96F500\",\"colorSecundario\":\"#FFFFFF\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/pagina")).andExpect(jsonPath("$.tema.modo").value("CLARO"));

        guardarTema(NORTE, superadmin, "{\"colorPrincipal\":\"#96F500\",\"colorSecundario\":\"#FFFFFF\",\"modo\":\"NEON\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value("modo: CLARO u OSCURO"));
    }

    @Test
    void unTemaInvalidoSeRechaza() throws Exception {
        guardarTema(NORTE, superadmin, "{\"colorPrincipal\":\"azul\",\"colorSecundario\":\"#445566\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.startsWith("colorPrincipal:")));
        guardarTema(NORTE, superadmin, "{\"logo\":\"" + fotoPrivada + "\",\"colorPrincipal\":\"#000000\",\"colorSecundario\":\"#FFFFFF\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.startsWith("logo:")));
    }

    @Test
    void elSuperadminTambienDisenia() throws Exception {
        GimnasioActual g = alta("pag-super", "pag-super.localhost");
        Cookie s = superadminEn(g, "pag-super.localhost");
        guardar("pag-super.localhost", s, contenido(portada("Diseñada por el superadmin"))).andExpect(status().isNoContent());
        publicar("pag-super.localhost", s).andExpect(status().isNoContent());
        assertThat(enGimnasio(g, () -> base.jdbc().queryForObject(
                "SELECT publicada_por FROM pagina_version WHERE estado = 'PUBLICADA'", String.class))).startsWith("superadmin:");
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void elAdministradorDelGimnasioNoTocaLaPagina() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/pagina/borrador").cookie(admin)).andExpect(status().isForbidden());
        guardar(NORTE, admin, contenido(portada("No"))).andExpect(status().isForbidden());
        publicar(NORTE, admin).andExpect(status().isForbidden());
    }

    @Test
    void sinSesionSoloSeVeLaPaginaPublicada() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/pagina")).andExpect(status().isOk());
        mvc.perform(get("http://" + NORTE + "/api/pagina/borrador")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/pagina/versiones")).andExpect(status().isUnauthorized());
    }

    @Test
    void cadaGimnasioTieneSuPagina() throws Exception {
        guardar(SUR, disenadorSur, contenido(portada("Esto es Sur"))).andExpect(status().isNoContent());
        publicar(SUR, disenadorSur).andExpect(status().isNoContent());

        mvc.perform(get("http://" + SUR + "/api/pagina")).andExpect(jsonPath("$.bloques[0].titulo").value("Esto es Sur"));
        String norteJson = mvc.perform(get("http://" + NORTE + "/api/pagina")).andReturn().getResponse().getContentAsString();
        assertThat(norteJson).doesNotContain("Esto es Sur");
        // Y el diseñador de Sur no puede tocar la de Norte con su sesión.
        guardar(NORTE, disenadorSur, contenido(portada("Hackeo"))).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ utilidades

    private static String portada(String titulo) {
        return "{\"tipo\":\"PORTADA\",\"visible\":true,\"titulo\":\"" + titulo + "\",\"fotos\":[]}";
    }

    private static String contenido(String... bloques) {
        return "{\"bloques\":[" + String.join(",", bloques) + "]}";
    }

    private ResultActions guardar(String host, Cookie sesion, String json) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(put("http://" + host + "/api/pagina/borrador").cookie(csrf, sesion)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions publicar(String host, Cookie sesion) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(post("http://" + host + "/api/pagina/publicar").cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue()));
    }

    private ResultActions guardarTema(String host, Cookie sesion, String json) throws Exception {
        Cookie csrf = csrf(host);
        return mvc.perform(put("http://" + host + "/api/pagina/tema").cookie(csrf, sesion)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String subirFoto(GimnasioActual gimnasio, String host, Cookie sesion, String visibilidad) throws Exception {
        Cookie csrf = csrf(host);
        String cuerpo = mvc.perform(multipart("http://" + host + "/api/media")
                        .file(new MockMultipartFile("archivo", "f.jpg", "image/jpeg", ImagenesDePrueba.jpeg(400, 300)))
                        .param("visibilidad", visibilidad).cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        procesador.procesarGimnasio(gimnasio.id());
        return com.jayway.jsonpath.JsonPath.read(cuerpo, "$.id");
    }

    /** El superadmin entra al panel y usa "Entrar a Gym X" (ADR-0003 §2). */
    private Cookie superadminEn(GimnasioActual gimnasio, String host) throws Exception {
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste("jefe@pag.com", "Jefe", CLAVE);
            return null;
        });
        Cookie csrfPanel = mvc.perform(get("http://" + PANEL + "/api/panel/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
        Cookie panel = mvc.perform(post("http://" + PANEL + "/api/panel/sesion/ingresar").cookie(csrfPanel)
                        .header("X-XSRF-TOKEN", csrfPanel.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jefe@pag.com\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        Cookie csrf2 = mvc.perform(get("http://" + PANEL + "/api/panel/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
        String url = com.jayway.jsonpath.JsonPath.read(mvc.perform(post("http://" + PANEL + "/api/panel/gimnasios/" + gimnasio.id() + "/entrar")
                        .cookie(csrf2, panel).header("X-XSRF-TOKEN", csrf2.getValue()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.url");
        String token = url.substring(url.indexOf("#t=") + 3);
        Cookie csrf = csrf(host);
        Cookie sesion = mvc.perform(post("http://" + host + "/api/soporte/canjear").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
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

    private GimnasioActual alta(String slug, String host) {
        ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, "Gym " + slug, List.of(host)));
        return new GimnasioActual(alta.gimnasioId(), slug, "Gym " + slug, ZoneId.of("UTC"));
    }

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
