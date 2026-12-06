package com.gimnasio.inscripcion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.notificaciones.Correo;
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

/** ADR-0014: lista, ficha, baja y revisión final de alumnos, de punta a punta con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GestionAlumnosIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String SIMPLE = "alu-simple.localhost";
    private static final String COMPLETO = "alu-completo.localhost";
    private static final Pattern TOKEN = Pattern.compile("/invitacion#t=([A-Za-z0-9_-]{43})");
    private static final String DATOS = """
            {"dni":"30123456","direccion":"Av. Siempre Viva 742","emergenciaNombre":"Marta Pérez",
             "emergenciaTelefono":"1155550000","objetivo":"FUERZA"}""";
    private static final String DOCS = "[{\"codigo\":\"DESLINDE\",\"version\":1},{\"codigo\":\"PRIVACIDAD\",\"version\":1}]";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual simple;
    private GimnasioActual completo;
    private Cookie recepcion;
    private Cookie admin;
    private Cookie recepcionCompleto;

    @BeforeAll
    void preparar() throws Exception {
        simple = alta("alu-simple", "Alu Simple", SIMPLE);
        completo = alta("alu-completo", "Alu Completo", COMPLETO);
        en(completo, () -> base.jdbc().update("UPDATE configuracion_gimnasio SET valor = 'COMPLETO' WHERE clave = 'inscripcion.modo'"));
        recepcion = sesion(simple, SIMPLE, "recepcion@alu.com", "RECEPCION");
        admin = sesion(simple, SIMPLE, "admin@alu.com", "ADMINISTRADOR");
        recepcionCompleto = sesion(completo, COMPLETO, "recepcion@alu.com", "RECEPCION");
    }

    // ------------------------------------------------------------ revisión final

    @Test
    void aprobarLaRevisionActivaAlAlumnoConElRolYPuedeEntrar() throws Exception {
        long inscripcion = enRevision("aprobar@alu.com");
        assertThat(mvc.perform(get("http://" + COMPLETO + "/api/inscripciones").param("estado", "EN_REVISION")
                .cookie(recepcionCompleto)).andReturn().getResponse().getContentAsString()).contains("aprobar@alu.com");

        enviar(post("http://" + COMPLETO + "/api/inscripciones/" + inscripcion + "/revision/aprobar"), recepcionCompleto, "{}")
                .andExpect(status().isNoContent());
        // Dos veces no: ya no está en revisión.
        enviar(post("http://" + COMPLETO + "/api/inscripciones/" + inscripcion + "/revision/aprobar"), recepcionCompleto, "{}")
                .andExpect(status().isNotFound());

        Map<String, Object> fila = en(completo, () -> base.jdbc().queryForMap("""
                SELECT a.estado AS alumno, u.estado AS usuario, i.estado AS inscripcion FROM alumno a
                JOIN usuario u ON u.id = a.usuario_id JOIN inscripcion i ON i.alumno_id = a.id WHERE a.email = 'aprobar@alu.com'"""));
        assertThat(fila).containsEntry("alumno", "ACTIVO").containsEntry("usuario", "ACTIVO").containsEntry("inscripcion", "APROBADA");
        assertThat(en(completo, () -> usuarios.rolesDe("aprobar@alu.com"))).containsExactly("ALUMNO");
        assertThat(CorreosEnMemoria.ultimoPara("aprobar@alu.com").orElseThrow().asunto()).startsWith("¡Bienvenido/a");
        ingresar(COMPLETO, "aprobar@alu.com", "1234").andExpect(status().isNoContent());
    }

    @Test
    void pedirUnaCorreccionMandaElMotivoYUnEnlaceNuevo() throws Exception {
        long inscripcion = enRevision("corregir@alu.com");
        enviar(post("http://" + COMPLETO + "/api/inscripciones/" + inscripcion + "/revision/corregir"), recepcionCompleto, "{}")
                .andExpect(status().isBadRequest());
        enviar(post("http://" + COMPLETO + "/api/inscripciones/" + inscripcion + "/revision/corregir"), recepcionCompleto,
                "{\"motivo\":\"El DNI no coincide con la foto\"}").andExpect(status().isNoContent());

        Correo correo = CorreosEnMemoria.ultimoPara("corregir@alu.com").orElseThrow();
        assertThat(correo.texto()).contains("El DNI no coincide con la foto");
        Matcher m = TOKEN.matcher(correo.texto());
        assertThat(m.find()).isTrue();
        assertThat(en(completo, () -> base.jdbc().queryForObject("SELECT estado FROM inscripcion WHERE id = ?", String.class,
                inscripcion))).isEqualTo("FICHA_PENDIENTE");

        // Corrige con el enlace nuevo y vuelve a la revisión.
        Cookie ficha = abrir(COMPLETO, m.group(1));
        enviar(post("http://" + COMPLETO + "/api/ficha/enviar"), ficha,
                "{\"datos\":" + DATOS.replace("30123456", "30123457") + ",\"documentos\":" + DOCS + ",\"clave\":\"1234\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EN_REVISION"));
    }

    @Test
    void rechazarEsGenericoParaElInteresadoYDejaAlAlumnoInactivo() throws Exception {
        long inscripcion = enRevision("rechazar@alu.com");
        enviar(post("http://" + COMPLETO + "/api/inscripciones/" + inscripcion + "/revision/rechazar"), recepcionCompleto,
                "{\"motivo\":\"Deuda anterior\"}").andExpect(status().isNoContent());
        assertThat(CorreosEnMemoria.ultimoPara("rechazar@alu.com").orElseThrow().texto()).doesNotContain("Deuda");
        Map<String, Object> fila = en(completo, () -> base.jdbc().queryForMap("""
                SELECT a.estado AS alumno, i.estado AS inscripcion, i.motivo_rechazo AS motivo FROM alumno a
                JOIN inscripcion i ON i.alumno_id = a.id WHERE a.email = 'rechazar@alu.com'"""));
        assertThat(fila).containsEntry("alumno", "INACTIVO").containsEntry("inscripcion", "RECHAZADA")
                .containsEntry("motivo", "Deuda anterior");
    }

    // ------------------------------------------------------------ lista y ficha

    @Test
    void buscaSinImportarAcentosFiltraPorEstadoYPagina() throws Exception {
        inscribirSinCorreo("Aníbal", "Zúñiga");
        inscribirSinCorreo("Anibal", "Otro");
        inscribirSinCorreo("Berta", "Zuniga");

        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "anibal").cookie(recepcion))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.alumnos[0].apellido").value("Otro"));
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "ZUÑIGA").cookie(recepcion))
                .andExpect(jsonPath("$.total").value(2));
        // "Nombre Apellido" y "Apellido Nombre" encuentran a la misma persona.
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "zuniga berta").cookie(recepcion))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "berta zuniga").cookie(recepcion))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "berta otro").cookie(recepcion))
                .andExpect(jsonPath("$.total").value(0));
        // Un % no es comodín: busca el carácter.
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "%").cookie(recepcion))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("estado", "FICHA_INCOMPLETA").param("q", "zu")
                .cookie(recepcion)).andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.porPagina").value(25));
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("estado", "INVENTADO").cookie(recepcion))
                .andExpect(status().isBadRequest());
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").param("q", "zu").param("pagina", "1").cookie(recepcion))
                .andExpect(jsonPath("$.alumnos.length()").value(0)).andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void editaLaFichaYQuedaEnLaAuditoriaSinLosDatos() throws Exception {
        long id = alumnoDe(inscribirSinCorreo("Edi", "Tado"));
        enviar(put("http://" + SIMPLE + "/api/alumnos/" + id), admin, """
                {"nombre":"Edith","apellido":"Tado","celular":"1166667777","fechaNacimiento":"1985-03-04","ficha":%s}
                """.formatted(DATOS)).andExpect(status().isNoContent());
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos/" + id).cookie(recepcion)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Edith")).andExpect(jsonPath("$.ficha.dni").value("30123456"))
                .andExpect(jsonPath("$.esMenor").value(false)).andExpect(jsonPath("$.estadoInscripcion").value("FICHA_PENDIENTE"));
        String detalle = en(simple, () -> base.jdbc().queryForObject(
                "SELECT COALESCE(detalle, '') FROM auditoria WHERE accion = 'ALUMNO_EDITADO' AND recurso_id = ?", String.class, id));
        assertThat(detalle).doesNotContain("30123456");

        enviar(put("http://" + SIMPLE + "/api/alumnos/" + id), admin,
                "{\"nombre\":\"\",\"apellido\":\"Tado\",\"celular\":\"x\",\"fechaNacimiento\":\"1985-03-04\",\"ficha\":{\"dni\":\"!\"}}")
                .andExpect(status().isBadRequest());
        enviar(put("http://" + SIMPLE + "/api/alumnos/999999"), admin,
                "{\"nombre\":\"A\",\"apellido\":\"B\",\"celular\":\"1166667777\",\"fechaNacimiento\":\"1985-03-04\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void laBajaSuspendeLaCuentaYCierraSusSesionesYSePuedeReactivar() throws Exception {
        long id = alumnoActivoConCuenta("baja@alu.com");
        Cookie alumno = ingresarYObtener(SIMPLE, "baja@alu.com", "1234");
        mvc.perform(get("http://" + SIMPLE + "/api/sesion/yo").cookie(alumno)).andExpect(status().isOk());

        enviar(post("http://" + SIMPLE + "/api/alumnos/" + id + "/baja"), recepcion, "{\"motivo\":\"Se mudó\"}")
                .andExpect(status().isNoContent());
        enviar(post("http://" + SIMPLE + "/api/alumnos/" + id + "/baja"), recepcion, "{}").andExpect(status().isConflict());
        mvc.perform(get("http://" + SIMPLE + "/api/sesion/yo").cookie(alumno)).andExpect(status().isUnauthorized());
        ingresar(SIMPLE, "baja@alu.com", "1234").andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos/" + id).cookie(recepcion)).andExpect(jsonPath("$.estado").value("INACTIVO"));

        enviar(post("http://" + SIMPLE + "/api/alumnos/" + id + "/reactivar"), recepcion, "{}").andExpect(status().isNoContent());
        enviar(post("http://" + SIMPLE + "/api/alumnos/" + id + "/reactivar"), recepcion, "{}").andExpect(status().isConflict());
        ingresar(SIMPLE, "baja@alu.com", "1234").andExpect(status().isNoContent());
    }

    @Test
    void permisosYCadaGimnasioVeLoSuyo() throws Exception {
        long id = alumnoDe(inscribirSinCorreo("Per", "Misos"));
        Cookie alumno = sesion(simple, SIMPLE, "alumno-suelto@alu.com", "ALUMNO");
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + SIMPLE + "/api/alumnos").cookie(alumno)).andExpect(status().isForbidden());
        enviar(post("http://" + SIMPLE + "/api/alumnos/" + id + "/baja"), alumno, "{}").andExpect(status().isForbidden());
        // El id de un alumno de Simple no existe en la base de Completo.
        mvc.perform(get("http://" + COMPLETO + "/api/alumnos/" + id).cookie(recepcionCompleto)).andExpect(status().isNotFound());
        mvc.perform(get("http://" + COMPLETO + "/api/alumnos/" + id).cookie(recepcion)).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------ utilidades

    /** En el gimnasio COMPLETO: inscribe con correo, completa la ficha por invitación y queda EN_REVISION. */
    private long enRevision(String email) throws Exception {
        String token = inscribirConCorreo(COMPLETO, recepcionCompleto, email);
        Cookie ficha = abrir(COMPLETO, token);
        enviar(post("http://" + COMPLETO + "/api/ficha/enviar"), ficha,
                "{\"datos\":" + DATOS + ",\"documentos\":" + DOCS + ",\"clave\":\"1234\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EN_REVISION"));
        return en(completo, () -> base.jdbc().queryForObject(
                "SELECT i.id FROM inscripcion i JOIN alumno a ON a.id = i.alumno_id WHERE a.email = ?", Long.class, email));
    }

    /** En el gimnasio SIMPLE: inscribe con correo y completa la ficha: queda ACTIVO con cuenta y clave 1234. */
    private long alumnoActivoConCuenta(String email) throws Exception {
        Cookie ficha = abrir(SIMPLE, inscribirConCorreo(SIMPLE, recepcion, email));
        enviar(post("http://" + SIMPLE + "/api/ficha/enviar"), ficha,
                "{\"datos\":" + DATOS + ",\"documentos\":" + DOCS + ",\"clave\":\"1234\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ACTIVO"));
        return en(simple, () -> base.jdbc().queryForObject("SELECT id FROM alumno WHERE email = ?", Long.class, email));
    }

    private String inscribirConCorreo(String host, Cookie quien, String email) throws Exception {
        enviar(post("http://" + host + "/api/inscripciones"), quien, "{\"nombre\":\"Nombre\",\"apellido\":\"Apellido\",\"email\":\""
                + email + "\",\"celular\":\"1155551234\",\"fechaNacimiento\":\"1990-05-10\"}").andExpect(status().isCreated());
        Matcher m = TOKEN.matcher(CorreosEnMemoria.ultimoPara(email).orElseThrow().texto());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private long inscribirSinCorreo(String nombre, String apellido) throws Exception {
        String cuerpo = enviar(post("http://" + SIMPLE + "/api/inscripciones"), recepcion, "{\"nombre\":\"" + nombre
                + "\",\"apellido\":\"" + apellido + "\",\"celular\":\"1155551234\",\"fechaNacimiento\":\"1960-02-02\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(cuerpo, "$.id")).longValue();
    }

    private long alumnoDe(long inscripcion) throws Exception {
        return en(simple, () -> base.jdbc().queryForObject("SELECT alumno_id FROM inscripcion WHERE id = ?", Long.class, inscripcion));
    }

    private Cookie abrir(String host, String token) throws Exception {
        Cookie sesion = enviar(post("http://" + host + "/api/invitacion/abrir"), null, "{\"token\":\"" + token + "\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private ResultActions ingresar(String host, String email, String clave) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/sesion/ingresar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"clave\":\"" + clave + "\"}"));
    }

    private Cookie ingresarYObtener(String host, String email, String clave) throws Exception {
        Cookie sesion = ingresar(host, email, clave).andExpect(status().isNoContent()).andReturn().getResponse()
                .getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, Cookie sesion, String json) throws Exception {
        String host = pedido.buildRequest(new org.springframework.mock.web.MockServletContext()).getServerName();
        Cookie csrf = cookieCsrf(host);
        pedido.header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(sesion == null ? pedido.cookie(csrf) : pedido.cookie(csrf, sesion));
    }

    private Cookie sesion(GimnasioActual gimnasio, String host, String email, String rol) throws Exception {
        en(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste(email, "Personal de prueba", CLAVE);
            usuarios.asignarRol(email, rol);
            return null;
        });
        return ingresarYObtener(host, email, CLAVE);
    }

    private Cookie cookieCsrf(String host) throws Exception {
        return mvc.perform(get("http://" + host + "/api/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private GimnasioActual alta(String slug, String nombre, String host) {
        ResultadoAlta resultado = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(host)));
        return new GimnasioActual(resultado.gimnasioId(), slug, nombre, ZoneId.of("UTC"));
    }

    private static <T> T en(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
