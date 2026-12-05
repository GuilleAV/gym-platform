package com.gimnasio.entrenamiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** ADR-0012 §3 / RUT-02: rutinas versionadas, de punta a punta con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RutinasIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "rut-norte.localhost";
    private static final String SUR = "rut-sur.localhost";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual norte;
    private Cookie profesor;
    private Cookie recepcion;
    private Cookie alumnoSesion;
    private Cookie profesorSur;
    private long alumno;
    private long sentadilla;
    private long plancha;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("rut-norte", "Rut Norte", NORTE);
        GimnasioActual sur = alta("rut-sur", "Rut Sur", SUR);
        profesor = sesion(norte, NORTE, "profe@rut.com", "PROFESOR");
        recepcion = sesion(norte, NORTE, "recepcion@rut.com", "RECEPCION");
        alumnoSesion = sesion(norte, NORTE, "alumno@rut.com", "ALUMNO");
        profesorSur = sesion(sur, SUR, "profe@rut.com", "PROFESOR");
        alumno = en(() -> {
            base.jdbc().update("INSERT INTO alumno (nombre, apellido, celular, fecha_nacimiento) VALUES ('Lucía', 'Gómez', '1155550000', '1995-01-01')");
            return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        });
        sentadilla = en(() -> base.jdbc().queryForObject("SELECT id FROM ejercicio WHERE codigo = 'SENTADILLA_BARRA'", Long.class));
        plancha = en(() -> base.jdbc().queryForObject("SELECT id FROM ejercicio WHERE codigo = 'PLANCHA'", Long.class));
    }

    @Test
    void elProfesorBuscaAlAlumnoSinImportarAcentos() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/rutinas/alumnos").param("q", "lucia gomez").cookie(profesor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(alumno));
    }

    @Test
    void armarPublicarYVolverAPublicarGuardaCadaVersionSinTocarLaAnterior() throws Exception {
        long rutina = crearRutina("Fuerza 3 días");
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(profesor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.alumno").value("Lucía Gómez"))
                .andExpect(jsonPath("$.publicada").doesNotExist()).andExpect(jsonPath("$.borrador").doesNotExist());

        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, contenido("22.5")).andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(profesor))
                .andExpect(jsonPath("$.borrador.dias[0].nombre").value("Día A"))
                .andExpect(jsonPath("$.borrador.dias[0].ejercicios[0].nombre").value("Sentadilla con barra"))
                .andExpect(jsonPath("$.borrador.dias[0].ejercicios[0].series[0].pesoSugerido").value(22.5))
                .andExpect(jsonPath("$.borrador.dias[1].ejercicios[0].series[0].segundos").value(45));

        enviar(post("http://" + NORTE + "/api/rutinas/" + rutina + "/publicar"), profesor, "").andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(profesor))
                .andExpect(jsonPath("$.publicada.numero").value(1)).andExpect(jsonPath("$.borrador").doesNotExist());
        enviar(post("http://" + NORTE + "/api/rutinas/" + rutina + "/publicar"), profesor, "").andExpect(status().isConflict());

        // Versión 2: sube el peso. La 1 queda intacta (es lo que el alumno tenía indicado antes).
        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, contenido("25")).andExpect(status().isNoContent());
        enviar(post("http://" + NORTE + "/api/rutinas/" + rutina + "/publicar"), profesor, "").andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(profesor))
                .andExpect(jsonPath("$.publicada.numero").value(2))
                .andExpect(jsonPath("$.publicada.dias[0].ejercicios[0].series[0].pesoSugerido").value(25))
                .andExpect(jsonPath("$.versiones.length()").value(2));
        List<BigDecimal> pesos = en(() -> base.jdbc().queryForList("""
                SELECT s.peso_sugerido FROM serie_planificada s JOIN rutina_ejercicio re ON re.id = s.rutina_ejercicio_id
                JOIN rutina_dia d ON d.id = re.dia_id JOIN rutina_version v ON v.id = d.version_id
                WHERE v.rutina_id = ? AND s.numero = 1 AND re.ejercicio_id = ? ORDER BY v.numero
                """, BigDecimal.class, rutina, sentadilla));
        assertThat(pesos).containsExactly(new BigDecimal("22.50"), new BigDecimal("25.00"));
        mvc.perform(get("http://" + NORTE + "/api/rutinas").param("alumnoId", Long.toString(alumno)).cookie(profesor))
                .andExpect(jsonPath("$[?(@.id == " + rutina + ")].versionPublicada").value(2));
    }

    @Test
    void validaElContenidoYDiceDondeEstaCadaError() throws Exception {
        long rutina = crearRutina("Con errores");
        String malo = """
                {"dias":[{"nombre":"Día A","ejercicios":[
                  {"ejercicioId":%d,"series":[{"segundos":30,"pesoSugerido":10.555}]},
                  {"ejercicioId":999999,"series":[{"repeticiones":10}]},
                  {"ejercicioId":%d,"videoUrl":"http://x.com","series":[{"repeticiones":10}]}]}]}
                """.formatted(sentadilla, plancha);
        String errores = enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, malo)
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(errores).contains("dias[0].ejercicios[0].series[0].repeticiones")
                .contains("dias[0].ejercicios[0].series[0].pesoSugerido")
                .contains("dias[0].ejercicios[1].ejercicioId")
                .contains("dias[0].ejercicios[2].videoUrl")
                .contains("dias[0].ejercicios[2].series[0].segundos");
        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, "{\"dias\":[]}")
                .andExpect(status().isBadRequest());
        enviar(post("http://" + NORTE + "/api/rutinas"), profesor, "{\"alumnoId\":999999,\"nombre\":\"X\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void unaRutinaArchivadaNoSeEditaHastaReactivarlaYElBorradorSePuedeDescartar() throws Exception {
        long rutina = crearRutina("Para archivar");
        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, contenido("10")).andExpect(status().isNoContent());
        enviar(delete("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, "").andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(profesor)).andExpect(jsonPath("$.borrador").doesNotExist());

        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/activa"), profesor, "{\"activa\":false}").andExpect(status().isNoContent());
        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, contenido("10")).andExpect(status().isConflict());
        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/activa"), profesor, "{\"activa\":true}").andExpect(status().isNoContent());
        enviar(put("http://" + NORTE + "/api/rutinas/" + rutina + "/borrador"), profesor, contenido("10")).andExpect(status().isNoContent());
    }

    @Test
    void soloProfesorYAdministradorArmanRutinasYCadaGimnasioVeLasSuyas() throws Exception {
        long rutina = crearRutina("Privada de Norte");
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina)).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(alumnoSesion)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/rutinas/" + rutina).cookie(recepcion)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + SUR + "/api/rutinas/" + rutina).cookie(profesor)).andExpect(status().isUnauthorized());
        // IDOR: con permiso en Sur, el id de una rutina de Norte no existe en la base de Sur.
        mvc.perform(get("http://" + SUR + "/api/rutinas/" + rutina).cookie(profesorSur)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ utilidades

    private String contenido(String peso) {
        return """
                {"vigenteDesde":"2026-12-01","dias":[
                  {"nombre":"Día A","ejercicios":[{"ejercicioId":%d,"descansoSeg":90,"nota":"Bajar lento",
                    "series":[{"repeticiones":10,"pesoSugerido":%s},{"repeticiones":8,"pesoSugerido":%s}]}]},
                  {"nombre":"Día B","ejercicios":[{"ejercicioId":%d,"series":[{"segundos":45},{"segundos":45}]}]}]}
                """.formatted(sentadilla, peso, peso, plancha);
    }

    private long crearRutina(String nombre) throws Exception {
        String cuerpo = enviar(post("http://" + NORTE + "/api/rutinas"), profesor,
                "{\"alumnoId\":" + alumno + ",\"nombre\":\"" + nombre + "\",\"objetivo\":\"Ganar fuerza\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) com.jayway.jsonpath.JsonPath.read(cuerpo, "$.id")).longValue();
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, Cookie sesion, String json) throws Exception {
        String host = pedido.buildRequest(new org.springframework.mock.web.MockServletContext()).getServerName();
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(pedido.cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(json));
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
