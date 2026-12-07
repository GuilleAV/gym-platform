package com.gimnasio.entrenamiento;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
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
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/**
 * ADR-0012 §4 / RUT-03: el alumno registra lo que hace, sin tocar lo indicado, y ve su progreso.
 *
 * <p>Los tests comparten la rutina de Lucía; el de progreso publica una versión nueva, por eso va al final (Order).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EntrenamientoIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "ent-norte.localhost";
    private static final String SUR = "ent-sur.localhost";
    private static final String PROFE = "profe@ent.com";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired Rutinas rutinas;

    private GimnasioActual norte;
    private Cookie lucia;
    private Cookie ana;
    private Cookie profesor;
    private Cookie sinFicha;
    private Cookie luciaEnSur;
    private long alumnaLucia;
    private long sentadilla;
    private long plancha;
    private long rutina;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("ent-norte", "Ent Norte", NORTE);
        GimnasioActual sur = alta("ent-sur", "Ent Sur", SUR);
        lucia = sesion(norte, NORTE, "lucia@ent.com", "ALUMNO");
        ana = sesion(norte, NORTE, "ana@ent.com", "ALUMNO");
        sinFicha = sesion(norte, NORTE, "suelto@ent.com", "ALUMNO");
        profesor = sesion(norte, NORTE, PROFE, "PROFESOR");
        luciaEnSur = sesion(sur, SUR, "lucia@ent.com", "ALUMNO");
        alumnaLucia = alumno("Lucía", "lucia@ent.com");
        alumno("Ana", "ana@ent.com");
        sentadilla = en(() -> base.jdbc().queryForObject("SELECT id FROM ejercicio WHERE codigo = 'SENTADILLA_BARRA'", Long.class));
        plancha = en(() -> base.jdbc().queryForObject("SELECT id FROM ejercicio WHERE codigo = 'PLANCHA'", Long.class));
        rutina = en(() -> rutinas.crear(alumnaLucia, "Fuerza", null, PROFE).orElseThrow());
        publicar("40");
    }

    @Test
    @Order(1)
    void elAlumnoVeSuRutinaEntrenaYLoIndicadoNoCambia() throws Exception {
        long dia = primerDia();
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento").cookie(lucia)).andExpect(status().isOk())
                .andExpect(jsonPath("$.rutinas[0].nombre").value("Fuerza"))
                .andExpect(jsonPath("$.rutinas[0].publicada.dias[0].ejercicios[0].nombre").value("Sentadilla con barra"))
                // Los músculos llegan con cada ejercicio, para el mapa muscular (ADR-0017), en orden alfabético.
                .andExpect(jsonPath("$.rutinas[0].publicada.dias[0].ejercicios[0].principales[0]").value("CUADRICEPS"))
                .andExpect(jsonPath("$.rutinas[0].publicada.dias[0].ejercicios[0].principales[1]").value("GLUTEOS"))
                .andExpect(jsonPath("$.rutinas[0].publicada.dias[0].ejercicios[0].secundarios.length()").value(3));

        long sesion = empezar(dia);
        // Tocar dos veces "Empezar" devuelve la misma sesión.
        assertThat(empezar(dia)).isEqualTo(sesion);
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento").cookie(lucia))
                .andExpect(jsonPath("$.sesionEnCurso").value(sesion));

        String plan = mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(lucia))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.plan.ejercicios[0].series[0].pesoSugerido").value(40))
                .andReturn().getResponse().getContentAsString();
        long sentadillaDelDia = ((Number) JsonPath.read(plan, "$.plan.ejercicios[0].id")).longValue();
        long planchaDelDia = ((Number) JsonPath.read(plan, "$.plan.ejercicios[1].id")).longValue();

        // Hizo más peso que el indicado: queda lo que hizo, y lo indicado sigue en 40.
        serie(sesion, sentadillaDelDia, 1, "\"repeticiones\":10,\"peso\":42.5", 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        serie(sesion, sentadillaDelDia, 2, "\"repeticiones\":8,\"peso\":45", 1).andExpect(jsonPath("$.version").value(2));
        serie(sesion, planchaDelDia, 1, "\"segundos\":50", 2).andExpect(jsonPath("$.version").value(3));
        // Corrige la serie 2 y después la borra (repeticiones y segundos vacíos).
        serie(sesion, sentadillaDelDia, 2, "\"repeticiones\":9,\"peso\":45", 3).andExpect(status().isOk());
        serie(sesion, sentadillaDelDia, 2, "\"peso\":45", 4).andExpect(status().isOk());

        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(lucia))
                .andExpect(jsonPath("$.series.length()").value(2))
                .andExpect(jsonPath("$.series[0].peso").value(42.5))
                .andExpect(jsonPath("$.plan.ejercicios[0].series[0].pesoSugerido").value(40));
        BigDecimal indicado = en(() -> base.jdbc().queryForObject(
                "SELECT peso_sugerido FROM serie_planificada WHERE rutina_ejercicio_id = ? AND numero = 1", BigDecimal.class,
                sentadillaDelDia));
        assertThat(indicado).isEqualByComparingTo("40");

        enviar(post("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion + "/terminar"), lucia, "{\"version\":5}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(6));
        // Repetir el pedido no cambia nada.
        enviar(post("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion + "/terminar"), lucia, "{\"version\":6}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(6));
    }

    @Test
    @Order(2)
    void conUnNumeroDeVersionViejoNoPisaLoQueAnotoOtroDispositivo() throws Exception {
        long sesion = empezar(segundoDia());
        long ejercicio = primerEjercicioDe(sesion);
        serie(sesion, ejercicio, 1, "\"segundos\":30", 0).andExpect(status().isOk());
        // La tablet todavía cree que va por la versión 0.
        serie(sesion, ejercicio, 1, "\"segundos\":99", 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.version").value(1));
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(lucia))
                .andExpect(jsonPath("$.series[0].segundos").value(30));
    }

    @Test
    @Order(3)
    void validaLaSerieSegunComoSeMideElEjercicio() throws Exception {
        long sesion = empezar(segundoDia());
        long ejercicio = primerEjercicioDe(sesion); // plancha: se mide en tiempo
        String errores = serie(sesion, ejercicio, 25, "\"repeticiones\":10,\"peso\":10.555", 0)
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(errores).contains("numero").contains("repeticiones: este ejercicio se mide en tiempo").contains("peso");
        // Un ejercicio que no es de este día.
        serie(sesion, 999999, 1, "\"segundos\":10", 0).andExpect(status().isBadRequest());
    }

    @Test
    @Order(5)
    void elProgresoJuntaElMismoEjercicioAunqueLaRutinaCambieDeVersion() throws Exception {
        long sesionV1 = empezar(primerDia());
        serie(sesionV1, primerEjercicioDe(sesionV1), 1, "\"repeticiones\":10,\"peso\":50", 0).andExpect(status().isOk());
        en(() -> base.jdbc().update("UPDATE sesion_entrenamiento SET fecha = '2026-01-10', estado = 'TERMINADA' WHERE id = ?", sesionV1));

        publicar("55"); // versión nueva: otros ids de ejercicio del día
        long sesionV2 = empezar(primerDia());
        String sesion = mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesionV2).cookie(lucia))
                .andReturn().getResponse().getContentAsString();
        // Le muestra lo que hizo la vez pasada con ese ejercicio, aunque fue en otra versión.
        assertThat(((Number) JsonPath.read(sesion, "$.laVezPasada['" + sentadilla + "'][0].peso")).doubleValue()).isEqualTo(50.0);
        serie(sesionV2, primerEjercicioDe(sesionV2), 1, "\"repeticiones\":10,\"peso\":60", 0).andExpect(status().isOk());

        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/progreso").cookie(lucia))
                .andExpect(jsonPath("$[?(@.ejercicioId == " + sentadilla + ")].nombre").value("Sentadilla con barra"));
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/progreso/" + sentadilla).cookie(lucia))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fecha").value("2026-01-10"))
                .andExpect(jsonPath("$[0].pesoMaximo").value(50))
                .andExpect(jsonPath("$[0].volumen").value(500))
                .andExpect(jsonPath("$[-1].pesoMaximo").value(60));
        // El profesor ve el mismo progreso.
        mvc.perform(get("http://" + NORTE + "/api/rutinas/progreso/" + sentadilla).param("alumnoId", Long.toString(alumnaLucia))
                .cookie(profesor)).andExpect(status().isOk()).andExpect(jsonPath("$[0].pesoMaximo").value(50));
    }

    @Test
    @Order(4)
    void cadaAlumnoVeSoloLoSuyoYCadaGimnasioLoDeEl() throws Exception {
        long sesion = empezar(primerDia());
        long ejercicio = primerEjercicioDe(sesion);
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento").cookie(profesor)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento").cookie(sinFicha)).andExpect(status().isNotFound());
        // IDOR: Ana no ve ni escribe en la sesión de Lucía, ni empieza un día de la rutina de Lucía.
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(ana)).andExpect(status().isNotFound());
        serie(sesion, ejercicio, 1, "\"repeticiones\":1", 0, ana).andExpect(status().isNotFound());
        enviar(post("http://" + NORTE + "/api/mi-entrenamiento/sesiones"), ana, "{\"diaId\":" + primerDia() + "}")
                .andExpect(status().isNotFound());
        // El alumno de rutinas no puede armar rutinas.
        mvc.perform(get("http://" + NORTE + "/api/rutinas/progreso").param("alumnoId", "1").cookie(lucia))
                .andExpect(status().isForbidden());
        // Otro gimnasio: la sesión de Norte no existe en Sur (y allí Lucía no tiene ficha).
        mvc.perform(get("http://" + SUR + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(luciaEnSur))
                .andExpect(status().isNotFound());
        mvc.perform(get("http://" + SUR + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(lucia))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------ utilidades

    private void publicar(String peso) throws Exception {
        ContenidoRutina contenido = new ContenidoRutina(null, null, List.of(
                new ContenidoRutina.DiaPlan("Día A", List.of(
                        new ContenidoRutina.EjercicioPlan(sentadilla, 90, null, null, List.of(
                                new ContenidoRutina.SeriePlan(10, null, new BigDecimal(peso)),
                                new ContenidoRutina.SeriePlan(8, null, new BigDecimal(peso)))),
                        new ContenidoRutina.EjercicioPlan(plancha, 60, null, null, List.of(
                                new ContenidoRutina.SeriePlan(null, 45, null))))),
                new ContenidoRutina.DiaPlan("Día B", List.of(
                        new ContenidoRutina.EjercicioPlan(plancha, 60, null, null, List.of(
                                new ContenidoRutina.SeriePlan(null, 30, null)))))));
        en(() -> {
            assertThat(rutinas.guardarBorrador(rutina, contenido, PROFE)).isInstanceOf(Rutinas.Resultado.Hecho.class);
            assertThat(rutinas.publicar(rutina, PROFE)).isInstanceOf(Rutinas.Resultado.Hecho.class);
            return null;
        });
    }

    private long primerDia() throws Exception {
        return diaPublicado(1);
    }

    private long segundoDia() throws Exception {
        return diaPublicado(2);
    }

    private long diaPublicado(int orden) throws Exception {
        return en(() -> base.jdbc().queryForObject("""
                SELECT d.id FROM rutina_dia d JOIN rutina_version v ON v.id = d.version_id
                WHERE v.rutina_id = ? AND v.estado = 'PUBLICADA' AND d.orden = ?""", Long.class, rutina, orden));
    }

    private long primerEjercicioDe(long sesion) throws Exception {
        String cuerpo = mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(lucia))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(cuerpo, "$.plan.ejercicios[0].id")).longValue();
    }

    private long empezar(long dia) throws Exception {
        String cuerpo = enviar(post("http://" + NORTE + "/api/mi-entrenamiento/sesiones"), lucia, "{\"diaId\":" + dia + "}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(cuerpo, "$.id")).longValue();
    }

    private ResultActions serie(long sesion, long rutinaEjercicio, int numero, String campos, int version) throws Exception {
        return serie(sesion, rutinaEjercicio, numero, campos, version, lucia);
    }

    private ResultActions serie(long sesion, long rutinaEjercicio, int numero, String campos, int version, Cookie quien)
            throws Exception {
        return enviar(put("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion + "/series"), quien,
                "{\"rutinaEjercicioId\":%d,\"numero\":%d,%s,\"version\":%d}".formatted(rutinaEjercicio, numero, campos, version));
    }

    private long alumno(String nombre, String email) throws Exception {
        return en(() -> {
            long usuario = usuarios.idDe(email).orElseThrow();
            base.jdbc().update("""
                    INSERT INTO alumno (nombre, apellido, celular, fecha_nacimiento, email, usuario_id)
                    VALUES (?, 'Prueba', '1155550000', '1995-01-01', ?, ?)""", nombre, email, usuario);
            return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        });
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
