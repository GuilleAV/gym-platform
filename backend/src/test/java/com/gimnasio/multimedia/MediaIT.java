package com.gimnasio.multimedia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;

import javax.imageio.ImageIO;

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

import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.multimedia.imagen.ImagenesDePrueba;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** Paso 4 (ADR-0004): el diseñador sube fotos, se procesan en segundo plano y se sirven con sus permisos. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MediaIT extends MysqlPlataformaContenedor {

    private static final String NORTE = "media-norte.localhost";
    private static final String SUR = "media-sur.localhost";
    private static final String CLAVE = "clave-de-prueba";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired ProcesadorDeMedia procesador;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual norte;
    private GimnasioActual sur;
    private Cookie disenadorNorte;
    private Cookie adminNorte;
    private Cookie disenadorSur;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("media-norte", NORTE);
        sur = alta("media-sur", SUR);
        disenadorNorte = sesion(norte, NORTE, "disenio@norte.com", "DISENADOR");
        adminNorte = sesion(norte, NORTE, "admin@norte.com", "ADMINISTRADOR");
        disenadorSur = sesion(sur, SUR, "disenio@sur.com", "DISENADOR");
    }

    // ------------------------------------------------------------------ camino feliz

    @Test
    void elDisenadorSubeUnaFotoQueSeProcesaYSeSirveEnSusCuatroVersiones() throws Exception {
        String id = subir(NORTE, disenadorNorte, foto("foto.jpg", ImagenesDePrueba.jpeg(3000, 2000)), "PUBLICA")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.estado").value("PROCESANDO"))
                .andReturn().getResponse().getContentAsString().replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        procesador.procesarGimnasio(norte.id());

        mvc.perform(get("http://" + NORTE + "/api/media").cookie(disenadorNorte))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].estado").value("LISTO"))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].ancho").value(3000));
        byte[] chica = mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/320"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", Matchers.containsString("immutable")))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(ImageIO.read(new ByteArrayInputStream(chica)).getWidth()).isEqualTo(320);
        for (String variante : List.of("original", "800", "1600")) {
            mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/" + variante)).andExpect(status().isOk());
        }
        assertThat(enGimnasio(norte, () -> base.jdbc().queryForObject(
                "SELECT clave_entrante IS NULL FROM media WHERE uuid = ?", Boolean.class, id)))
                .as("lo subido se borra después de procesarlo").isTrue();
    }

    @Test
    void losArchivosQuedanEnLaCarpetaDelGimnasio() throws Exception {
        String id = subirYProcesar(norte, NORTE, disenadorNorte, ImagenesDePrueba.png(500, 400), "PUBLICA");
        assertThat(Files.exists(CARPETA_MEDIA.resolve("gym_%03d/media/%s/800.jpg".formatted(norte.id(), id)))).isTrue();
    }

    // ---------------------------------------------------------------- validaciones

    @Test
    void unArchivoQueNoEsUnaFotoSeRechazaAunqueDigaSerJpg() throws Exception {
        subir(NORTE, disenadorNorte, new MockMultipartFile("archivo", "foto.jpg", "image/jpeg",
                "<html><script>alert(1)</script></html>".getBytes()), "PUBLICA")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(Matchers.containsString("JPG, PNG o WebP")));
    }

    @Test
    void unaFotoDaniadaSeRechazaAlSubirla() throws Exception {
        byte[] cortada = java.util.Arrays.copyOf(ImagenesDePrueba.jpeg(800, 600), 50);
        subir(NORTE, disenadorNorte, foto("rota.jpg", cortada), "PUBLICA").andExpect(status().isBadRequest());
    }

    @Test
    void unaVisibilidadInventadaSeRechaza() throws Exception {
        subir(NORTE, disenadorNorte, foto("f.jpg", ImagenesDePrueba.jpeg(100, 100)), "SECRETA").andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void elAdministradorDelGimnasioNoTocaLasFotosDeLaPagina() throws Exception {
        subir(NORTE, adminNorte, foto("f.jpg", ImagenesDePrueba.jpeg(100, 100)), "PUBLICA").andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/media").cookie(adminNorte)).andExpect(status().isForbidden());
    }

    @Test
    void sinSesionNoSeSubeNiSeLista() throws Exception {
        subir(NORTE, null, foto("f.jpg", ImagenesDePrueba.jpeg(100, 100)), "PUBLICA").andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/media")).andExpect(status().isUnauthorized());
    }

    @Test
    void unaFotoPrivadaNoLaVeNadieQueNoPuedaAdministrarlas() throws Exception {
        String id = subirYProcesar(norte, NORTE, disenadorNorte, ImagenesDePrueba.jpeg(400, 300), "PRIVADA");

        mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/800")).andExpect(status().isNotFound());
        mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/800").cookie(adminNorte)).andExpect(status().isNotFound());
        mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/800").cookie(disenadorNorte))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")));
    }

    @Test
    void unaFotoDeUnGimnasioNoSeVeDesdeOtro() throws Exception {
        String id = subirYProcesar(norte, NORTE, disenadorNorte, ImagenesDePrueba.jpeg(400, 300), "PUBLICA");
        mvc.perform(get("http://" + SUR + "/api/media/" + id + "/800")).andExpect(status().isNotFound());
        // El diseñador de Sur no puede borrarla: en la base de Sur esa foto no existe.
        Cookie csrfSur = csrf(SUR);
        mvc.perform(delete("http://" + SUR + "/api/media/" + id).cookie(disenadorSur, csrfSur)
                .header("X-XSRF-TOKEN", csrfSur.getValue())).andExpect(status().isNotFound());
        mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/800")).andExpect(status().isOk());
    }

    @Test
    void unaVarianteOUnIdInventadosResponden404() throws Exception {
        String id = subirYProcesar(norte, NORTE, disenadorNorte, ImagenesDePrueba.jpeg(400, 300), "PUBLICA");
        mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/9999")).andExpect(status().isNotFound());
        mvc.perform(get("http://" + NORTE + "/api/media/no-es-un-uuid/800")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ borrar

    @Test
    void borrarSacaLaFotoYSusArchivos() throws Exception {
        String id = subirYProcesar(norte, NORTE, disenadorNorte, ImagenesDePrueba.jpeg(400, 300), "PUBLICA");
        Cookie csrf = csrf(NORTE);
        mvc.perform(delete("http://" + NORTE + "/api/media/" + id).cookie(disenadorNorte, csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());

        mvc.perform(get("http://" + NORTE + "/api/media/" + id + "/800")).andExpect(status().isNotFound());
        assertThat(Files.exists(CARPETA_MEDIA.resolve("gym_%03d/media/%s".formatted(norte.id(), id)).resolve("800.jpg"))).isFalse();
        List<String> acciones = enGimnasio(norte, () -> base.jdbc().queryForList(
                "SELECT accion FROM auditoria WHERE detalle = ?", String.class, id));
        assertThat(acciones).containsExactly("MEDIA_SUBIDA", "MEDIA_BORRADA");
    }

    // ------------------------------------------------------------------ utilidades

    private String subirYProcesar(GimnasioActual gimnasio, String host, Cookie sesion, byte[] bytes, String visibilidad)
            throws Exception {
        String cuerpo = subir(host, sesion, foto("f.jpg", bytes), visibilidad).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        procesador.procesarGimnasio(gimnasio.id());
        return com.jayway.jsonpath.JsonPath.read(cuerpo, "$.id");
    }

    private ResultActions subir(String host, Cookie sesion, MockMultipartFile archivo, String visibilidad) throws Exception {
        Cookie csrf = csrf(host);
        var pedido = multipart("http://" + host + "/api/media").file(archivo).param("visibilidad", visibilidad)
                .header("X-XSRF-TOKEN", csrf.getValue());
        return mvc.perform(sesion == null ? pedido.cookie(csrf) : pedido.cookie(csrf, sesion));
    }

    private static MockMultipartFile foto(String nombre, byte[] bytes) {
        return new MockMultipartFile("archivo", nombre, MediaType.IMAGE_JPEG_VALUE, bytes);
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
