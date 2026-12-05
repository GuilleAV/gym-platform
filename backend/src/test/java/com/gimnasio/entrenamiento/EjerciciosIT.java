package com.gimnasio.entrenamiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;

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
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** ADR-0012 / RUT-01: el catálogo de ejercicios, de fábrica y propios, con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EjerciciosIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "ej-norte.localhost";
    private static final String SUR = "ej-sur.localhost";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;

    private Cookie profesorNorte;
    private Cookie adminNorte;
    private Cookie recepcionNorte;
    private Cookie alumnoNorte;
    private Cookie profesorSur;

    @BeforeAll
    void preparar() throws Exception {
        GimnasioActual norte = alta("ej-norte", "Ej Norte", NORTE);
        GimnasioActual sur = alta("ej-sur", "Ej Sur", SUR);
        profesorNorte = sesion(norte, NORTE, "profe@ej.com", "PROFESOR");
        adminNorte = sesion(norte, NORTE, "admin@ej.com", "ADMINISTRADOR");
        recepcionNorte = sesion(norte, NORTE, "recepcion@ej.com", "RECEPCION");
        alumnoNorte = sesion(norte, NORTE, "alumno@ej.com", "ALUMNO");
        profesorSur = sesion(sur, SUR, "profe@ej.com", "PROFESOR");
    }

    @Test
    void cadaGimnasioArrancaConElCatalogoDeFabricaYSusMusculos() throws Exception {
        String todos = cuerpo(get("http://" + NORTE + "/api/ejercicios").param("ocultos", "true").cookie(profesorNorte));
        List<String> deFabrica = com.jayway.jsonpath.JsonPath.read(todos, "$[?(@.origen == 'FABRICA')].nombre");
        assertThat(deFabrica).hasSize(81);
        mvc.perform(get("http://" + NORTE + "/api/ejercicios").cookie(profesorNorte)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.nombre == 'Sentadilla con barra')].principales[*]")
                        .value(org.hamcrest.Matchers.containsInAnyOrder("CUADRICEPS", "GLUTEOS")))
                .andExpect(jsonPath("$[?(@.nombre == 'Sentadilla con barra')].origen").value("FABRICA"));
        mvc.perform(get("http://" + NORTE + "/api/ejercicios/musculos").cookie(profesorNorte)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(20));
    }

    @Test
    void laBusquedaIgnoraAcentosYMayusculasYSeFiltraPorGrupo() throws Exception {
        String porTexto = cuerpo(get("http://" + NORTE + "/api/ejercicios").param("q", "BICEPS").cookie(profesorNorte));
        assertThat(porTexto).contains("Curl de bíceps con barra").doesNotContain("Sentadilla");
        String piernas = cuerpo(get("http://" + NORTE + "/api/ejercicios").param("grupo", "PIERNAS").cookie(profesorNorte));
        assertThat(piernas).contains("Sentadilla con barra").doesNotContain("Press de banca con barra");
        // Un % en la búsqueda es un caracter más, no un comodín.
        mvc.perform(get("http://" + NORTE + "/api/ejercicios").param("q", "%").cookie(profesorNorte))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void elProfesorCreaUnEjercicioPropioQueSoloVeSuGimnasio() throws Exception {
        enviar(post("http://" + NORTE + "/api/ejercicios"), profesorNorte, ejercicio("Remo con banda elástica", "https://youtu.be/aB3dE5fG7hI"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNumber());
        String norte = cuerpo(get("http://" + NORTE + "/api/ejercicios").param("q", "banda elástica").cookie(profesorNorte));
        assertThat(norte).contains("\"origen\":\"GIMNASIO\"").contains("https://youtu.be/aB3dE5fG7hI");
        assertThat(cuerpo(get("http://" + SUR + "/api/ejercicios").param("q", "banda").cookie(profesorSur)))
                .doesNotContain("Remo con banda elástica");
        // El mismo nombre con otras mayúsculas o sin acento es el mismo ejercicio: no se duplica.
        enviar(post("http://" + NORTE + "/api/ejercicios"), adminNorte, ejercicio("REMO CON BANDA ELASTICA", null))
                .andExpect(status().isConflict());
    }

    @Test
    void validaLosDatosYElEnlaceDelVideo() throws Exception {
        enviar(post("http://" + NORTE + "/api/ejercicios"), profesorNorte,
                "{\"nombre\":\"\",\"equipo\":\"NAVE\",\"medida\":\"KILOS\",\"principales\":[],\"secundarios\":[\"INVENTADO\"],"
                        + "\"videoUrl\":\"http://sitio.com/v\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores.length()").value(6));
        enviar(post("http://" + NORTE + "/api/ejercicios"), profesorNorte,
                "{\"nombre\":\"Doble\",\"equipo\":\"OTRO\",\"medida\":\"REPETICIONES\",\"principales\":[\"BICEPS\"],"
                        + "\"secundarios\":[\"BICEPS\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("secundarios")));
    }

    @Test
    void losPropiosSeEditanYLosDeFabricaNo() throws Exception {
        String creado = enviar(post("http://" + NORTE + "/api/ejercicios"), profesorNorte, ejercicio("Sentadilla en Smith", null))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) com.jayway.jsonpath.JsonPath.read(creado, "$.id")).longValue();
        enviar(put("http://" + NORTE + "/api/ejercicios/" + id), profesorNorte, ejercicio("Sentadilla en máquina Smith", null))
                .andExpect(status().isNoContent());
        assertThat(cuerpo(get("http://" + NORTE + "/api/ejercicios").param("q", "Smith").cookie(profesorNorte)))
                .contains("Sentadilla en máquina Smith");

        long deFabrica = idDe("Sentadilla con barra");
        enviar(put("http://" + NORTE + "/api/ejercicios/" + deFabrica), profesorNorte, ejercicio("Mi sentadilla", null))
                .andExpect(status().isConflict());
        enviar(put("http://" + NORTE + "/api/ejercicios/999999"), profesorNorte, ejercicio("Nada", null))
                .andExpect(status().isNotFound());
    }

    @Test
    void cualquieraSePuedeOcultarYVolverAMostrar() throws Exception {
        long id = idDe("Remo ergómetro");
        enviar(put("http://" + NORTE + "/api/ejercicios/" + id + "/visible"), adminNorte, "{\"visible\":false}")
                .andExpect(status().isNoContent());
        assertThat(cuerpo(get("http://" + NORTE + "/api/ejercicios").param("q", "ergómetro").cookie(profesorNorte)))
                .doesNotContain("Remo ergómetro");
        assertThat(cuerpo(get("http://" + NORTE + "/api/ejercicios").param("q", "ergómetro").param("ocultos", "true")
                .cookie(profesorNorte))).contains("\"activo\":false");
        enviar(put("http://" + NORTE + "/api/ejercicios/" + id + "/visible"), adminNorte, "{\"visible\":true}")
                .andExpect(status().isNoContent());
    }

    @Test
    void soloProfesorYAdministradorUsanElCatalogo() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/ejercicios")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/ejercicios").cookie(alumnoNorte)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/ejercicios").cookie(recepcionNorte)).andExpect(status().isForbidden());
        enviar(post("http://" + NORTE + "/api/ejercicios"), alumnoNorte, ejercicio("Intruso", null)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + SUR + "/api/ejercicios").cookie(profesorNorte)).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------ utilidades

    private static String ejercicio(String nombre, String video) {
        return "{\"nombre\":\"%s\",\"descripcion\":\"De prueba\",\"equipo\":\"BANDA\",\"medida\":\"REPETICIONES\","
                .formatted(nombre) + "\"principales\":[\"DORSAL\"],\"secundarios\":[\"BICEPS\"]"
                + (video == null ? "" : ",\"videoUrl\":\"" + video + "\"") + "}";
    }

    private long idDe(String nombre) throws Exception {
        String lista = cuerpo(get("http://" + NORTE + "/api/ejercicios").param("q", nombre).param("ocultos", "true").cookie(adminNorte));
        List<Number> ids = com.jayway.jsonpath.JsonPath.read(lista, "$[?(@.nombre == '" + nombre + "')].id");
        return ids.getFirst().longValue();
    }

    private String cuerpo(MockHttpServletRequestBuilder pedido) throws Exception {
        return mvc.perform(pedido).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, Cookie sesion, String json) throws Exception {
        String host = pedido.buildRequest(new org.springframework.mock.web.MockServletContext()).getServerName();
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(pedido.cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private Cookie sesion(GimnasioActual gimnasio, String host, String email, String rol) throws Exception {
        enGimnasio(gimnasio, () -> {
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

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
