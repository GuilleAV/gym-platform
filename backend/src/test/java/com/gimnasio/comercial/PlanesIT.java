package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** ADR-0018 paso 1: planes e historial de precios, de punta a punta con MySQL real y dos gimnasios. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlanesIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "planes-norte.localhost";
    private static final String SUR = "planes-sur.localhost";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired Gimnasios gimnasios;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired Planes planes;
    @Autowired JsonMapper json;

    private GimnasioActual norte;
    private Cookie admin;
    private Cookie recepcion;
    private Cookie alumno;
    private Cookie adminSur;
    private LocalDate hoy;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("planes-norte", "Planes Norte", NORTE);
        GimnasioActual sur = alta("planes-sur", "Planes Sur", SUR);
        admin = sesion(norte, NORTE, "admin@planes.com", "ADMINISTRADOR");
        recepcion = sesion(norte, NORTE, "recepcion@planes.com", "RECEPCION");
        alumno = sesion(norte, NORTE, "alumno@planes.com", "ALUMNO");
        adminSur = sesion(sur, SUR, "admin@planes.com", "ADMINISTRADOR");
        // "Hoy" en la zona del gimnasio, la misma que usa el servidor (no la de la máquina que corre el test).
        hoy = en(planes::hoy);
    }

    @Test
    void creaUnMensualYUnPaqueteYLaRecepcionLosVeConSuPrecio() throws Exception {
        long libre = crear("Libre CA", "MENSUAL", null, null, "30000.50");
        long paquete = crear("Personalizado 8 CA", "PAQUETE", 8, 45, "48000");

        JsonNode lista = leer(get("http://" + NORTE + "/api/planes"), recepcion);
        JsonNode l = buscar(lista, libre);
        assertThat(l.get("tipo").asString()).isEqualTo("MENSUAL");
        assertThat(l.get("clases").isNull()).isTrue();
        assertThat(precio(l.get("precioActual"))).isEqualByComparingTo("30000.50");
        assertThat(l.get("proximoPrecio").isNull()).isTrue();
        JsonNode p = buscar(lista, paquete);
        assertThat(p.get("clases").asInt()).isEqualTo(8);
        assertThat(p.get("vigenciaDias").asInt()).isEqualTo(45);

        // El dinero se guarda exacto: DECIMAL(12,2), sin redondeos de punto flotante.
        assertThat(en(() -> base.jdbc().queryForObject("SELECT precio FROM plan_precio WHERE plan_id = ?",
                BigDecimal.class, libre))).isEqualTo(new BigDecimal("30000.50"));
        assertThat(auditorias(libre, "PLAN_CREADO")).isEqualTo(1);
    }

    @Test
    void unAumentoProgramadoNoCambiaElPrecioDeHoy() throws Exception {
        long id = crear("Funcional AU", "MENSUAL", null, null, "30000");
        LocalDate enUnMes = hoy.plusDays(30);
        agregarPrecio(id, "33000", enUnMes).andExpect(status().isCreated());

        JsonNode resumen = buscar(leer(get("http://" + NORTE + "/api/planes"), admin), id);
        assertThat(precio(resumen.get("precioActual"))).isEqualByComparingTo("30000");
        assertThat(precio(resumen.get("proximoPrecio").get("precio"))).isEqualByComparingTo("33000");
        assertThat(resumen.get("proximoPrecio").get("vigenteDesde").asString()).isEqualTo(enUnMes.toString());

        // El historial, del más nuevo al más viejo: el futuro se puede cancelar; el vigente no.
        JsonNode precios = leer(get("http://" + NORTE + "/api/planes/" + id), recepcion).get("precios");
        assertThat(precios).hasSize(2);
        assertThat(precios.get(0).get("vigente").asBoolean()).isFalse();
        assertThat(precios.get(0).get("cancelable").asBoolean()).isTrue();
        assertThat(precios.get(1).get("vigente").asBoolean()).isTrue();
        assertThat(precios.get(1).get("cancelable").asBoolean()).isFalse();

        // La API que van a usar las cuotas: el precio en cada fecha.
        assertThat(en(() -> planes.precioEn(id, hoy))).hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("30000"));
        assertThat(en(() -> planes.precioEn(id, enUnMes))).hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("33000"));
        assertThat(auditorias(id, "PLAN_PRECIO_PROGRAMADO")).isEqualTo(1);
    }

    @Test
    void losPreciosNoSonRetroactivosNiSeRepitenElMismoDia() throws Exception {
        long id = crear("Pilates RE", "MENSUAL", null, null, "25000");
        agregarPrecio(id, "27000", hoy.minusDays(1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("vigenteDesde: no puede ser anterior a hoy")));
        // Un plan NUEVO puede empezar a regir desde el primero del mes (no hay cuotas que cambiar), no antes.
        LocalDate primero = hoy.withDayOfMonth(1);
        enviar(post("http://" + NORTE + "/api/planes"), admin, """
                {"nombre":"Mes pasado RE","tipo":"MENSUAL","precio":1000,"vigenteDesde":"%s"}""".formatted(primero.minusDays(1)))
                .andExpect(status().isBadRequest());
        enviar(post("http://" + NORTE + "/api/planes"), admin, """
                {"nombre":"Desde el primero RE","tipo":"MENSUAL","precio":1000,"vigenteDesde":"%s"}""".formatted(primero))
                .andExpect(status().isCreated());

        // Ya hay un precio que empieza hoy (el de la creación): otro el mismo día es ambiguo.
        agregarPrecio(id, "26000", hoy).andExpect(status().isConflict());
        LocalDate despues = hoy.plusDays(10);
        agregarPrecio(id, "27000", despues).andExpect(status().isCreated());
        agregarPrecio(id, "28000", despues).andExpect(status().isConflict());
    }

    @Test
    void soloSeCancelaUnPrecioQueTodaviaNoRigeYNuncaElUnico() throws Exception {
        long id = crear("Spinning CN", "MENSUAL", null, null, "20000");
        long futuro = idDe(agregarPrecio(id, "22000", hoy.plusDays(5)).andExpect(status().isCreated()));
        long vigente = idVigente(id);

        enviar(delete("http://" + NORTE + "/api/planes/" + id + "/precios/" + vigente), admin, "")
                .andExpect(status().isConflict());
        enviar(delete("http://" + NORTE + "/api/planes/" + id + "/precios/" + futuro), admin, "")
                .andExpect(status().isNoContent());
        assertThat(leer(get("http://" + NORTE + "/api/planes/" + id), admin).get("precios")).hasSize(1);
        assertThat(auditorias(id, "PLAN_PRECIO_CANCELADO")).isEqualTo(1);

        // Un plan que todavía no empezó a regir tiene un solo precio, futuro: no se puede dejar sin precio.
        long nuevo = idDe(enviar(post("http://" + NORTE + "/api/planes"), admin, """
                {"nombre":"Empieza el mes que viene CN","tipo":"MENSUAL","precio":1000,"vigenteDesde":"%s"}"""
                .formatted(hoy.plusDays(20))).andExpect(status().isCreated()));
        assertThat(buscar(leer(get("http://" + NORTE + "/api/planes"), admin), nuevo).get("precioActual").isNull()).isTrue();
        enviar(delete("http://" + NORTE + "/api/planes/" + nuevo + "/precios/" + idVigenteOFuturo(nuevo)), admin, "")
                .andExpect(status().isConflict());

        // Un precio de otro plan no se cancela "por la ruta equivocada".
        long otro = crear("Otro CN", "MENSUAL", null, null, "1000");
        long futuroDelOtro = idDe(agregarPrecio(otro, "2000", hoy.plusDays(3)).andExpect(status().isCreated()));
        enviar(delete("http://" + NORTE + "/api/planes/" + id + "/precios/" + futuroDelOtro), admin, "")
                .andExpect(status().isNotFound());
    }

    @Test
    void dosPlanesActivosNoPuedenLlamarseIgual() throws Exception {
        long viejo = crear("Musculación NO", "MENSUAL", null, null, "30000");
        // Sin distinguir mayúsculas ni tildes.
        enviar(post("http://" + NORTE + "/api/planes"), admin, cuerpo("musculacion no", "MENSUAL", null, null, "31000"))
                .andExpect(status().isConflict());

        // Desactivado, deja de ofrecerse y libera el nombre.
        enviar(put("http://" + NORTE + "/api/planes/" + viejo + "/activo"), admin, "{\"activo\":false}")
                .andExpect(status().isNoContent());
        assertThat(ids(leer(get("http://" + NORTE + "/api/planes"), admin))).doesNotContain(viejo);
        assertThat(ids(leer(get("http://" + NORTE + "/api/planes?incluirInactivos=true"), admin))).contains(viejo);
        crear("Musculación NO", "MENSUAL", null, null, "35000");

        // Reactivar el viejo chocaría con el nuevo.
        enviar(put("http://" + NORTE + "/api/planes/" + viejo + "/activo"), admin, "{\"activo\":true}")
                .andExpect(status().isConflict());
    }

    @Test
    void editarCambiaNombreYDescripcionPeroNoElTipoNiLasClases() throws Exception {
        long id = crear("Paquete ED", "PAQUETE", 4, 30, "16000");
        enviar(put("http://" + NORTE + "/api/planes/" + id), admin,
                "{\"nombre\":\"Paquete 4 clases ED\",\"descripcion\":\"Para empezar\",\"tipo\":\"MENSUAL\",\"clases\":99}")
                .andExpect(status().isNoContent());
        JsonNode plan = leer(get("http://" + NORTE + "/api/planes/" + id), admin).get("plan");
        assertThat(plan.get("nombre").asString()).isEqualTo("Paquete 4 clases ED");
        assertThat(plan.get("descripcion").asString()).isEqualTo("Para empezar");
        assertThat(plan.get("tipo").asString()).isEqualTo("PAQUETE");
        assertThat(plan.get("clases").asInt()).isEqualTo(4);

        enviar(put("http://" + NORTE + "/api/planes/" + id), admin, "{\"nombre\":\"\"}").andExpect(status().isBadRequest());
        enviar(put("http://" + NORTE + "/api/planes/999999"), admin, "{\"nombre\":\"X\"}").andExpect(status().isNotFound());
    }

    @Test
    void validaLoQueSeCarga() throws Exception {
        String errores = enviar(post("http://" + NORTE + "/api/planes"), admin,
                "{\"nombre\":\"\",\"tipo\":\"PAQUETE\",\"clases\":0,\"precio\":100.005}")
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(errores).contains("nombre: obligatorio", "clases: de 1 a 999", "vigenciaDias: de 1 a 3660",
                "precio: hasta 2 decimales");
        enviar(post("http://" + NORTE + "/api/planes"), admin, "").andExpect(status().isBadRequest());
        long id = crear("Validar VA", "MENSUAL", null, null, "1000");
        enviar(post("http://" + NORTE + "/api/planes/" + id + "/precios"), admin, "{\"precio\":-5}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores").value(org.hamcrest.Matchers.hasItems("precio: mayor que cero", "vigenteDesde: obligatorio")));
        enviar(put("http://" + NORTE + "/api/planes/" + id + "/activo"), admin, "{}").andExpect(status().isBadRequest());
    }

    @Test
    void laRecepcionSoloMiraYElAlumnoNiEsoYSinSesionNada() throws Exception {
        long id = crear("Permisos PE", "MENSUAL", null, null, "1000");
        mvc.perform(get("http://" + NORTE + "/api/planes/" + id).cookie(recepcion)).andExpect(status().isOk());
        enviar(post("http://" + NORTE + "/api/planes"), recepcion, cuerpo("De la recepción PE", "MENSUAL", null, null, "1"))
                .andExpect(status().isForbidden());
        enviar(post("http://" + NORTE + "/api/planes/" + id + "/precios"), recepcion,
                "{\"precio\":2000,\"vigenteDesde\":\"" + hoy.plusDays(1) + "\"}").andExpect(status().isForbidden());
        enviar(put("http://" + NORTE + "/api/planes/" + id + "/activo"), recepcion, "{\"activo\":false}")
                .andExpect(status().isForbidden());

        mvc.perform(get("http://" + NORTE + "/api/planes").cookie(alumno)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/planes")).andExpect(status().isUnauthorized());
    }

    @Test
    void unAdministradorDeOtroGimnasioNoVeNiTocaLosPlanesDeEste() throws Exception {
        long id = crear("Secreto de Norte AI", "MENSUAL", null, null, "1000");
        mvc.perform(get("http://" + SUR + "/api/planes/" + id).cookie(adminSur)).andExpect(status().isNotFound());
        assertThat(leer(get("http://" + SUR + "/api/planes?incluirInactivos=true"), adminSur).toString())
                .doesNotContain("Secreto de Norte AI");
        enviar(put("http://" + SUR + "/api/planes/" + id), adminSur, "{\"nombre\":\"Hackeado\"}").andExpect(status().isNotFound());
        enviar(post("http://" + SUR + "/api/planes/" + id + "/precios"), adminSur,
                "{\"precio\":1,\"vigenteDesde\":\"" + hoy.plusDays(1) + "\"}").andExpect(status().isNotFound());
        enviar(put("http://" + SUR + "/api/planes/" + id + "/activo"), adminSur, "{\"activo\":false}").andExpect(status().isNotFound());

        // La sesión de Sur tampoco sirve en el dominio de Norte.
        int conSesionAjena = mvc.perform(get("http://" + NORTE + "/api/planes/" + id).cookie(adminSur))
                .andReturn().getResponse().getStatus();
        assertThat(conSesionAjena).isIn(401, 403, 404);
        assertThat(leer(get("http://" + NORTE + "/api/planes/" + id), admin).get("plan").get("nombre").asString())
                .isEqualTo("Secreto de Norte AI");
    }

    // ------------------------------------------------------------------ auxiliares

    private long crear(String nombre, String tipo, Integer clases, Integer dias, String precio) throws Exception {
        return idDe(enviar(post("http://" + NORTE + "/api/planes"), admin, cuerpo(nombre, tipo, clases, dias, precio))
                .andExpect(status().isCreated()));
    }

    private static String cuerpo(String nombre, String tipo, Integer clases, Integer dias, String precio) {
        return "{\"nombre\":\"%s\",\"tipo\":\"%s\",\"clases\":%s,\"vigenciaDias\":%s,\"precio\":%s}"
                .formatted(nombre, tipo, clases, dias, precio);
    }

    private ResultActions agregarPrecio(long planId, String precio, LocalDate desde) throws Exception {
        return enviar(post("http://" + NORTE + "/api/planes/" + planId + "/precios"), admin,
                "{\"precio\":" + precio + ",\"vigenteDesde\":\"" + desde + "\"}");
    }

    private long idVigente(long planId) throws Exception {
        for (JsonNode p : leer(get("http://" + NORTE + "/api/planes/" + planId), admin).get("precios")) {
            if (p.get("vigente").asBoolean()) {
                return p.get("id").asLong();
            }
        }
        throw new AssertionError("el plan no tiene precio vigente");
    }

    private long idVigenteOFuturo(long planId) throws Exception {
        return leer(get("http://" + NORTE + "/api/planes/" + planId), admin).get("precios").get(0).get("id").asLong();
    }

    private long idDe(ResultActions resultado) throws Exception {
        return json.readTree(resultado.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode leer(MockHttpServletRequestBuilder pedido, Cookie sesion) throws Exception {
        return json.readTree(mvc.perform(pedido.cookie(sesion)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static JsonNode buscar(JsonNode lista, long id) {
        for (JsonNode plan : lista) {
            if (plan.get("id").asLong() == id) {
                return plan;
            }
        }
        throw new AssertionError("no está el plan " + id);
    }

    private static List<Long> ids(JsonNode lista) {
        java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
        lista.forEach(p -> ids.add(p.get("id").asLong()));
        return ids;
    }

    private static BigDecimal precio(JsonNode valor) {
        return valor.decimalValue();
    }

    private int auditorias(long planId, String accion) throws Exception {
        return en(() -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE recurso = 'plan' AND recurso_id = ? AND accion = ?",
                Integer.class, planId, accion));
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
        // El gimnasio tal como lo ve el servidor (con su zona horaria real), no uno armado a mano.
        return gimnasios.activoPorId(id).orElseThrow();
    }

    private <T> T en(Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(norte, operacion);
    }
}
