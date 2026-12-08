package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** ADR-0018 paso 2: el plan de cada alumno, de punta a punta con MySQL real y dos gimnasios. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MembresiasIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "memb-norte.localhost";
    private static final String SUR = "memb-sur.localhost";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired Gimnasios gimnasios;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired Planes planes;
    @Autowired Membresias membresias;
    @Autowired JsonMapper json;

    private GimnasioActual norte;
    private Cookie admin;
    private Cookie recepcion;
    private Cookie alumnoConCuenta;
    private Cookie adminSur;
    private LocalDate hoy;
    private long libre;
    private long funcional;
    private long paquete;
    private long desactivado;
    private long sinPrecioTodavia;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("memb-norte", "Memb Norte", NORTE);
        GimnasioActual sur = alta("memb-sur", "Memb Sur", SUR);
        admin = sesion(norte, NORTE, "admin@memb.com", "ADMINISTRADOR");
        recepcion = sesion(norte, NORTE, "recepcion@memb.com", "RECEPCION");
        alumnoConCuenta = sesion(norte, NORTE, "alumno@memb.com", "ALUMNO");
        adminSur = sesion(sur, SUR, "admin@memb.com", "ADMINISTRADOR");
        hoy = en(planes::hoy);
        LocalDate primero = hoy.withDayOfMonth(1);
        libre = plan("Libre", "MENSUAL", null, null, primero);
        funcional = plan("Funcional", "MENSUAL", null, null, primero);
        paquete = plan("Personalizado 8", "PAQUETE", 8, 30, primero);
        desactivado = plan("Viejo", "MENSUAL", null, null, primero);
        en(() -> planes.cambiarActivo(desactivado, false, "test"));
        sinPrecioTodavia = plan("Empieza en diez días", "MENSUAL", null, null, hoy.plusDays(10));
    }

    @Test
    void laRecepcionAsignaUnMensualYLeSumaUnPaquete() throws Exception {
        long alumno = alumno("ACTIVO");
        asignar(alumno, libre, null).andExpect(status().isCreated());
        asignar(alumno, paquete, null).andExpect(status().isCreated());

        JsonNode lista = membresiasDe(alumno, recepcion);
        assertThat(lista).hasSize(2);
        JsonNode mensual = porPlan(lista, "Libre");
        assertThat(mensual.get("estado").asString()).isEqualTo("VIGENTE");
        assertThat(mensual.get("desde").asString()).isEqualTo(hoy.toString());
        assertThat(mensual.get("hasta").isNull()).isTrue();
        JsonNode pack = porPlan(lista, "Personalizado 8");
        assertThat(pack.get("tipo").asString()).isEqualTo("PAQUETE");
        assertThat(pack.get("clases").asInt()).isEqualTo(8);
        // 30 días contando el de hoy.
        assertThat(pack.get("vence").asString()).isEqualTo(hoy.plusDays(29).toString());
        assertThat(auditorias(alumno, "MEMBRESIA_ASIGNADA")).isEqualTo(2);
    }

    @Test
    void loVendidoNoCambiaAunqueElPlanSeDesactive() throws Exception {
        long propio = plan("Pack de 4 RN", "PAQUETE", 4, 15, hoy);
        long alumno = alumno("ACTIVO");
        asignar(alumno, propio, null).andExpect(status().isCreated());
        // El gimnasio deja de vender ese paquete: al alumno le queda igual (RN-06), con sus 4 clases copiadas.
        en(() -> planes.cambiarActivo(propio, false, "test"));
        JsonNode pack = porPlan(membresiasDe(alumno, recepcion), "Pack de 4 RN");
        assertThat(pack.get("clases").asInt()).isEqualTo(4);
        assertThat(pack.get("estado").asString()).isEqualTo("VIGENTE");
        // Pero ya no se le puede vender a nadie más.
        asignar(alumno("ACTIVO"), propio, null).andExpect(status().isBadRequest());
    }

    @Test
    void unAlumnoTieneUnSoloMensualALaVez() throws Exception {
        long alumno = alumno("ACTIVO");
        asignar(alumno, libre, null).andExpect(status().isCreated());
        asignar(alumno, funcional, hoy.plusDays(5)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.containsString("Cambiar de plan")));
    }

    @Test
    void cambiarDePlanCierraElActualElDiaAnteriorYAbreElNuevo() throws Exception {
        long alumno = alumno("ACTIVO");
        asignar(alumno, libre, hoy.withDayOfMonth(1)).andExpect(status().isCreated());
        LocalDate cambio = hoy.plusDays(1);
        cambiar(alumno, funcional, cambio).andExpect(status().isCreated());

        JsonNode lista = membresiasDe(alumno, admin);
        JsonNode viejo = porPlan(lista, "Libre");
        assertThat(viejo.get("hasta").asString()).isEqualTo(hoy.toString());
        assertThat(viejo.get("motivoFin").asString()).isEqualTo("Cambio a Funcional");
        JsonNode nuevo = porPlan(lista, "Funcional");
        assertThat(nuevo.get("estado").asString()).isEqualTo("PROGRAMADA");
        assertThat(nuevo.get("desde").asString()).isEqualTo(cambio.toString());
        assertThat(auditorias(alumno, "MEMBRESIA_CAMBIO_DE_PLAN")).isEqualTo(1);

        // Al mismo plan, a un paquete, o sin mensual: no.
        cambiar(alumno, funcional, cambio.plusDays(1)).andExpect(status().isConflict());
        cambiar(alumno, paquete, cambio.plusDays(1)).andExpect(status().isBadRequest());
        cambiar(alumno("ACTIVO"), funcional, cambio).andExpect(status().isConflict());
    }

    @Test
    void validaFechasYPlanes() throws Exception {
        long alumno = alumno("ACTIVO");
        asignar(alumno, libre, hoy.withDayOfMonth(1).minusDays(1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("desde:")));
        asignar(alumno, libre, hoy.plusDays(91)).andExpect(status().isBadRequest());
        asignar(alumno, desactivado, null).andExpect(status().isBadRequest());
        asignar(alumno, 999_999, null).andExpect(status().isBadRequest());
        // El plan existe pero recién tiene precio dentro de diez días.
        asignar(alumno, sinPrecioTodavia, hoy).andExpect(status().isConflict());
        asignar(alumno, sinPrecioTodavia, hoy.plusDays(10)).andExpect(status().isCreated());
        enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias"), recepcion, "{}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void terminarCierraLaVigenteYAnulaLaQueTodaviaNoEmpezo() throws Exception {
        long alumno = alumno("ACTIVO");
        long vigente = idDe(asignar(alumno, libre, null).andExpect(status().isCreated()));
        long pack = idDe(asignar(alumno, paquete, hoy.plusDays(5)).andExpect(status().isCreated()));

        terminar(alumno, vigente, "{\"motivo\":\"Se mudó\"}").andExpect(status().isNoContent());
        terminar(alumno, vigente, "{}").andExpect(status().isConflict());
        JsonNode cerrada = porPlan(membresiasDe(alumno, recepcion), "Libre");
        assertThat(cerrada.get("hasta").asString()).isEqualTo(hoy.toString());
        assertThat(cerrada.get("motivoFin").asString()).isEqualTo("Se mudó");

        // La programada nunca rigió: se borra.
        terminar(alumno, pack, "{}").andExpect(status().isNoContent());
        assertThat(membresiasDe(alumno, recepcion)).hasSize(1);
        assertThat(auditorias(alumno, "MEMBRESIA_ANULADA")).isEqualTo(1);

        // Una membresía de otro alumno no existe por esta ruta (IDOR).
        long otro = alumno("ACTIVO");
        long ajena = idDe(asignar(otro, libre, null).andExpect(status().isCreated()));
        terminar(alumno, ajena, "{}").andExpect(status().isNotFound());
        terminar(otro, ajena, "{\"hasta\":\"" + hoy.minusDays(1) + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void darDeBajaAlAlumnoCierraSuMensualYNoSeLePuedeAsignarNada() throws Exception {
        long alumno = alumno("ACTIVO");
        asignar(alumno, libre, null).andExpect(status().isCreated());
        enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/baja"), recepcion, "{\"motivo\":\"Dejó\"}")
                .andExpect(status().isNoContent());

        JsonNode mensual = porPlan(membresiasDe(alumno, recepcion), "Libre");
        assertThat(mensual.get("hasta").asString()).isEqualTo(hoy.toString());
        assertThat(mensual.get("motivoFin").asString()).isEqualTo("Baja del alumno");
        asignar(alumno, funcional, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.containsString("dado de baja")));
    }

    @Test
    void dosRecepcionistasAlMismoTiempoNoLeDejanDosMensuales() throws Exception {
        long alumno = alumno("ACTIVO");
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            Callable<Resultado.Estado> intento = () -> {
                largada.await();
                return ContextoGimnasio.ejecutarPara(norte, () -> membresias.asignar(alumno, libre, null, "test").estado());
            };
            Future<Resultado.Estado> uno = hilos.submit(intento);
            Future<Resultado.Estado> dos = hilos.submit(intento);
            largada.countDown();
            assertThat(List.of(uno.get(), dos.get()))
                    .containsExactlyInAnyOrder(Resultado.Estado.OK, Resultado.Estado.CONFLICTO);
        } finally {
            hilos.shutdownNow();
        }
        assertThat(en(() -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM membresia WHERE alumno_id = ? AND tipo = 'MENSUAL'", Integer.class, alumno)))
                .isEqualTo(1);
    }

    @Test
    void elAlumnoNoVeLasMembresiasPorEstaRutaYSinSesionNada() throws Exception {
        long alumno = alumno("ACTIVO");
        mvc.perform(get("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias").cookie(alumnoConCuenta))
                .andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias")).andExpect(status().isUnauthorized());
        enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias"), alumnoConCuenta,
                "{\"planId\":" + libre + "}").andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/alumnos/999999/membresias").cookie(admin)).andExpect(status().isNotFound());
    }

    @Test
    void otroGimnasioNoVeNiTocaLasMembresiasDeEste() throws Exception {
        long alumno = alumno("ACTIVO");
        long id = idDe(asignar(alumno, libre, null).andExpect(status().isCreated()));
        // En Sur no hay alumnos: el id de Norte no existe ahí.
        mvc.perform(get("http://" + SUR + "/api/alumnos/" + alumno + "/membresias").cookie(adminSur))
                .andExpect(status().isNotFound());
        enviar(post("http://" + SUR + "/api/alumnos/" + alumno + "/membresias"), adminSur, "{\"planId\":" + libre + "}")
                .andExpect(status().isNotFound());
        enviar(post("http://" + SUR + "/api/alumnos/" + alumno + "/membresias/" + id + "/terminar"), adminSur, "{}")
                .andExpect(status().isNotFound());
        assertThat(porPlan(membresiasDe(alumno, admin), "Libre").get("estado").asString()).isEqualTo("VIGENTE");
    }

    // ------------------------------------------------------------------ auxiliares

    private ResultActions asignar(long alumno, long planId, LocalDate desde) throws Exception {
        return enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias"), recepcion,
                "{\"planId\":" + planId + (desde == null ? "" : ",\"desde\":\"" + desde + "\"") + "}");
    }

    private ResultActions cambiar(long alumno, long planId, LocalDate desde) throws Exception {
        return enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias/cambio"), recepcion,
                "{\"planId\":" + planId + ",\"desde\":\"" + desde + "\"}");
    }

    private ResultActions terminar(long alumno, long membresia, String cuerpo) throws Exception {
        return enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias/" + membresia + "/terminar"),
                recepcion, cuerpo);
    }

    private JsonNode membresiasDe(long alumno, Cookie sesion) throws Exception {
        return json.readTree(mvc.perform(get("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias").cookie(sesion))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static JsonNode porPlan(JsonNode lista, String plan) {
        for (JsonNode m : lista) {
            if (m.get("planNombre").asString().equals(plan)) {
                return m;
            }
        }
        throw new AssertionError("no tiene el plan " + plan);
    }

    private long plan(String nombre, String tipo, Integer clases, Integer dias, LocalDate desde) throws Exception {
        Resultado r = en(() -> planes.crear(
                new DatosPlan(nombre, null, tipo, clases, dias, new BigDecimal("30000"), desde), "test"));
        assertThat(r.estado()).isEqualTo(Resultado.Estado.OK);
        return r.id();
    }

    private long alumno(String estado) throws Exception {
        return en(() -> {
            base.jdbc().update("""
                    INSERT INTO alumno (nombre, apellido, celular, fecha_nacimiento, estado)
                    VALUES ('Ana', 'Prueba', '1155550000', '1990-05-10', ?)""", estado);
            return base.jdbc().queryForObject("SELECT MAX(id) FROM alumno", Long.class);
        });
    }

    private long idDe(ResultActions resultado) throws Exception {
        return json.readTree(resultado.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private int auditorias(long alumno, String accion) throws Exception {
        return en(() -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE recurso = 'alumno' AND recurso_id = ? AND accion = ?",
                Integer.class, alumno, accion));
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
        long id = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(host))).gimnasioId();
        return gimnasios.activoPorId(id).orElseThrow();
    }

    private <T> T en(Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(norte, operacion);
    }
}
