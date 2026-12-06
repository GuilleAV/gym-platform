package com.gimnasio.kiosco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.gimnasio.entrenamiento.ContenidoRutina;
import com.gimnasio.entrenamiento.Rutinas;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.MysqlPlataformaContenedor;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/** ADR-0016: el kiosco de punta a punta, con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KioscoIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "kio-norte.localhost";
    private static final String SUR = "kio-sur.localhost";
    private static final String PIN_LUCIA = "482915";
    private static final String PIN_ANA = "739164";
    private static final String DNI_LUCIA = "30.111.222";
    private static final String DNI_ANA = "28999888";
    private static final String COOKIE = "__Host-KIOSCO";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired Rutinas rutinas;

    private GimnasioActual norte;
    private Cookie admin;
    private Cookie recepcion;
    private Cookie lucia;
    private Cookie adminSur;
    private long alumnaAna;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("kio-norte", "Kio Norte", NORTE);
        GimnasioActual sur = alta("kio-sur", "Kio Sur", SUR);
        admin = sesion(norte, NORTE, "admin@kio.com", "ADMINISTRADOR");
        recepcion = sesion(norte, NORTE, "recepcion@kio.com", "RECEPCION");
        lucia = sesion(norte, NORTE, "lucia@kio.com", "ALUMNO");
        adminSur = sesion(sur, SUR, "admin@kio.com", "ADMINISTRADOR");
        long alumnaLucia = alumno("Lucía", "Gómez", DNI_LUCIA, "lucia@kio.com");
        alumnaAna = alumno("Ana", "Pérez", DNI_ANA, null);

        // Lucía elige su PIN y acepta aparecer en el tablero; a Ana (sin app) se lo carga la recepción.
        enviar(put("http://" + NORTE + "/api/mi-kiosco"), lucia,
                "{\"pin\":\"" + PIN_LUCIA + "\",\"alias\":\"Lu G.\",\"visible\":true}").andExpect(status().isNoContent());
        enviar(put("http://" + NORTE + "/api/alumnos/" + alumnaAna + "/pin-kiosco"), recepcion, "{\"pin\":\"" + PIN_ANA + "\"}")
                .andExpect(status().isNoContent());

        long sentadilla = en(() -> base.jdbc().queryForObject("SELECT id FROM ejercicio WHERE codigo = 'SENTADILLA_BARRA'", Long.class));
        en(() -> {
            long rutina = rutinas.crear(alumnaLucia, "Fuerza", null, "admin@kio.com").orElseThrow();
            rutinas.guardarBorrador(rutina, new ContenidoRutina(null, null, List.of(new ContenidoRutina.DiaPlan("Día A", List.of(
                    new ContenidoRutina.EjercicioPlan(sentadilla, 90, null, null,
                            List.of(new ContenidoRutina.SeriePlan(10, null, new BigDecimal("40")))))))), "admin@kio.com");
            rutinas.publicar(rutina, "admin@kio.com");
            return null;
        });
    }

    @Test
    void laTabletSeEnrolaConUnCodigoDeUnSoloUsoYSeRevoca() throws Exception {
        String cuerpo = enviar(post("http://" + NORTE + "/api/kiosco/terminales"), admin, "{\"nombre\":\"Tablet de la entrada\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String codigo = JsonPath.read(cuerpo, "$.codigo");
        long id = ((Number) JsonPath.read(cuerpo, "$.id")).longValue();
        assertThat(codigo).matches("[A-Z2-9]{8}");
        assertThat(en(() -> base.jdbc().queryForObject("SELECT hash_codigo FROM terminal_kiosco WHERE id = ?", String.class, id)))
                .as("en la base solo está el hash").isNotEqualTo(codigo).hasSize(64);

        ResultActions enrolada = enviar(post("http://" + NORTE + "/api/kiosco/enrolar"), null,
                "{\"codigo\":\"" + codigo.toLowerCase() + "\"}").andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", Matchers.allOf(Matchers.containsString("HttpOnly"),
                        Matchers.containsString("Secure"), Matchers.containsString("SameSite=Strict"))));
        Cookie tablet = enrolada.andReturn().getResponse().getCookie(COOKIE);
        assertThat(tablet).isNotNull();
        enviar(post("http://" + NORTE + "/api/kiosco/enrolar"), null, "{\"codigo\":\"" + codigo + "\"}")
                .andExpect(status().isNotFound());

        mvc.perform(get("http://" + NORTE + "/api/kiosco/terminal").cookie(tablet)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Tablet de la entrada"));
        mvc.perform(get("http://" + NORTE + "/api/kiosco/tablero")).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + NORTE + "/api/kiosco/terminales").cookie(admin))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].estado").value("ACTIVA"));

        enviar(post("http://" + NORTE + "/api/kiosco/terminales/" + id + "/revocar"), admin, "{}").andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/kiosco/tablero").cookie(tablet)).andExpect(status().isUnauthorized());
    }

    @Test
    void elPinTieneQueSerDeSeisNumerosYNoFacil() throws Exception {
        for (String pin : List.of("123456", "111111", "654321", "121212", "12345", "abcdef")) {
            enviar(put("http://" + NORTE + "/api/mi-kiosco"), lucia, "{\"pin\":\"" + pin + "\",\"alias\":\"Lu G.\",\"visible\":true}")
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("http://" + NORTE + "/api/mi-kiosco").cookie(lucia)).andExpect(jsonPath("$.tienePin").value(true))
                .andExpect(jsonPath("$.alias").value("Lu G.")).andExpect(jsonPath("$.aliasSugerido").value("Lucía G."));
        String hash = en(() -> base.jdbc().queryForObject("SELECT hash_pin FROM alumno_kiosco WHERE alumno_id = ?", String.class,
                alumnaAna));
        assertThat(hash).as("guardado con Argon2, no en claro").startsWith("$argon2id$").doesNotContain(PIN_ANA);
    }

    @Test
    void entreConDniYPinYElTableroMuestraSoloAQuienAceptoAparecer() throws Exception {
        Cookie tablet = nuevaTablet("Entrada");
        String mal = entrada(tablet, DNI_LUCIA, "999111").andExpect(status().isUnauthorized()).andReturn().getResponse()
                .getContentAsString();
        String inexistente = entrada(tablet, "11222333", PIN_LUCIA).andExpect(status().isUnauthorized()).andReturn()
                .getResponse().getContentAsString();
        assertThat(inexistente).as("no se puede averiguar qué DNI son alumnos").isEqualTo(mal);

        entrada(tablet, "30111222", PIN_LUCIA).andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value("Lucía"));
        entrada(tablet, DNI_LUCIA, PIN_LUCIA).andExpect(status().isOk()); // dos veces: no duplica
        entrada(tablet, DNI_ANA, PIN_ANA).andExpect(status().isOk());

        mvc.perform(get("http://" + NORTE + "/api/kiosco/tablero").cookie(tablet)).andExpect(status().isOk())
                .andExpect(jsonPath("$.presentes").value(Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.tarjetas[*].alias").value(Matchers.hasItem("Lu G.")))
                .andExpect(jsonPath("$.tarjetas[*].alias").value(Matchers.not(Matchers.hasItem(Matchers.containsString("Ana")))));
        assertThat(en(() -> base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM asistencia WHERE alumno_id = ? AND salida_ms IS NULL", Integer.class, alumnaAna))).isEqualTo(1);
    }

    @Test
    void cincoPinesMalosBloqueanAlAlumno() throws Exception {
        Cookie tablet = nuevaTablet("Bloqueo");
        long otra = alumno("Otra", "Persona", "27000111", null);
        enviar(put("http://" + NORTE + "/api/alumnos/" + otra + "/pin-kiosco"), recepcion, "{\"pin\":\"582047\"}")
                .andExpect(status().isNoContent());
        for (int i = 0; i < 5; i++) {
            entrada(tablet, "27000111", "000111").andExpect(status().isUnauthorized());
        }
        entrada(tablet, "27000111", "582047").andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        // Otra tablet tampoco: el bloqueo es del alumno.
        entrada(nuevaTablet("Otra"), "27000111", "582047").andExpect(status().isTooManyRequests());
    }

    @Test
    void conElPinVeSuRutinaAnotaSeriesYElCelularVeLoMismo() throws Exception {
        Cookie tablet = nuevaTablet("Sala");
        entrada(tablet, DNI_LUCIA, PIN_LUCIA).andExpect(status().isOk());
        long tarjeta = ((Number) JsonPath.read(mvc.perform(get("http://" + NORTE + "/api/kiosco/tablero").cookie(tablet))
                .andReturn().getResponse().getContentAsString(), "$.tarjetas[0].id")).longValue();

        String autorizacion = JsonPath.read(enviar(post("http://" + NORTE + "/api/kiosco/abrir"), tablet,
                "{\"tarjeta\":" + tarjeta + ",\"pin\":\"" + PIN_LUCIA + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.cierraSinUsoSegundos").value(120)).andReturn().getResponse().getContentAsString(),
                "$.autorizacion");

        String hoy = conAutorizacion(get("http://" + NORTE + "/api/kiosco/yo/hoy"), tablet, autorizacion, null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long dia = ((Number) JsonPath.read(hoy, "$.rutinas[0].publicada.dias[0].id")).longValue();
        long sesion = ((Number) JsonPath.read(conAutorizacion(post("http://" + NORTE + "/api/kiosco/yo/sesiones"), tablet,
                autorizacion, "{\"diaId\":" + dia + "}").andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id")).longValue();
        long ejercicio = ((Number) JsonPath.read(conAutorizacion(get("http://" + NORTE + "/api/kiosco/yo/sesiones/" + sesion),
                tablet, autorizacion, null).andReturn().getResponse().getContentAsString(), "$.plan.ejercicios[0].id")).longValue();
        conAutorizacion(put("http://" + NORTE + "/api/kiosco/yo/sesiones/" + sesion + "/series"), tablet, autorizacion,
                "{\"rutinaEjercicioId\":" + ejercicio + ",\"numero\":1,\"repeticiones\":10,\"peso\":42.5,\"version\":0}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        // El celular de Lucía ve la misma sesión con la serie anotada en la tablet, y no puede pisarla con datos viejos.
        mvc.perform(get("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion).cookie(lucia))
                .andExpect(jsonPath("$.series[0].peso").value(42.5)).andExpect(jsonPath("$.version").value(1));
        enviar(put("http://" + NORTE + "/api/mi-entrenamiento/sesiones/" + sesion + "/series"), lucia,
                "{\"rutinaEjercicioId\":" + ejercicio + ",\"numero\":1,\"repeticiones\":8,\"version\":0}")
                .andExpect(status().isConflict());
        assertThat(en(() -> base.jdbc().queryForObject("SELECT origen FROM sesion_entrenamiento WHERE id = ?", String.class, sesion)))
                .isEqualTo("KIOSCO");

        // La autorización es de ESA tablet: en otra no sirve.
        conAutorizacion(get("http://" + NORTE + "/api/kiosco/yo/hoy"), nuevaTablet("Ajena"), autorizacion, null)
                .andExpect(status().isUnauthorized());
        conAutorizacion(post("http://" + NORTE + "/api/kiosco/yo/cerrar"), tablet, autorizacion, "{}")
                .andExpect(status().isNoContent());
        conAutorizacion(get("http://" + NORTE + "/api/kiosco/yo/hoy"), tablet, autorizacion, null)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.motivo").value("AUTORIZACION"));
    }

    @Test
    void laAutorizacionSeCierraADosMinutosSinUsoYMeVoyCierraLaAsistencia() throws Exception {
        Cookie tablet = nuevaTablet("Inactividad");
        entrada(tablet, DNI_ANA, PIN_ANA).andExpect(status().isOk());
        String autorizacion = abrirConDni(tablet, DNI_ANA, PIN_ANA);
        en(() -> base.jdbc().update("UPDATE autorizacion_kiosco SET ultimo_uso_ms = ultimo_uso_ms - 121000"));
        conAutorizacion(get("http://" + NORTE + "/api/kiosco/yo/hoy"), tablet, autorizacion, null)
                .andExpect(status().isUnauthorized());

        String otra = abrirConDni(tablet, DNI_ANA, PIN_ANA);
        conAutorizacion(post("http://" + NORTE + "/api/kiosco/yo/salir"), tablet, otra, "{}").andExpect(status().isNoContent());
        assertThat(en(() -> base.jdbc().queryForObject(
                "SELECT salida_tipo FROM asistencia WHERE alumno_id = ? ORDER BY id DESC LIMIT 1", String.class, alumnaAna)))
                .isEqualTo("MANUAL");
        conAutorizacion(get("http://" + NORTE + "/api/kiosco/yo/hoy"), tablet, otra, null).andExpect(status().isUnauthorized());
    }

    @Test
    void permisosYCadaGimnasioConSusTablets() throws Exception {
        Cookie tablet = nuevaTablet("Norte");
        enviar(post("http://" + NORTE + "/api/kiosco/terminales"), recepcion, "{\"nombre\":\"x\"}").andExpect(status().isForbidden());
        enviar(put("http://" + NORTE + "/api/mi-kiosco"), recepcion, "{\"alias\":\"x\",\"visible\":true}")
                .andExpect(status().isForbidden());
        enviar(put("http://" + NORTE + "/api/alumnos/" + alumnaAna + "/pin-kiosco"), lucia, "{\"pin\":\"582047\"}")
                .andExpect(status().isForbidden());
        // La tablet de Norte no sirve en Sur (su token no existe en esa base).
        mvc.perform(get("http://" + SUR + "/api/kiosco/tablero").cookie(tablet)).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + SUR + "/api/kiosco/terminales").cookie(adminSur)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ------------------------------------------------------------ utilidades

    private Cookie nuevaTablet(String nombre) throws Exception {
        String codigo = JsonPath.read(enviar(post("http://" + NORTE + "/api/kiosco/terminales"), admin,
                "{\"nombre\":\"" + nombre + "\"}").andReturn().getResponse().getContentAsString(), "$.codigo");
        Cookie tablet = enviar(post("http://" + NORTE + "/api/kiosco/enrolar"), null, "{\"codigo\":\"" + codigo + "\"}")
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie(COOKIE);
        assertThat(tablet).isNotNull();
        return tablet;
    }

    private ResultActions entrada(Cookie tablet, String dni, String pin) throws Exception {
        return enviar(post("http://" + NORTE + "/api/kiosco/entrada"), tablet, "{\"dni\":\"" + dni + "\",\"pin\":\"" + pin + "\"}");
    }

    private String abrirConDni(Cookie tablet, String dni, String pin) throws Exception {
        return JsonPath.read(enviar(post("http://" + NORTE + "/api/kiosco/abrir"), tablet,
                "{\"dni\":\"" + dni + "\",\"pin\":\"" + pin + "\"}").andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(), "$.autorizacion");
    }

    private ResultActions conAutorizacion(MockHttpServletRequestBuilder pedido, Cookie tablet, String autorizacion, String json)
            throws Exception {
        pedido.header("X-Kiosco-Autorizacion", autorizacion);
        if (json == null) {
            return mvc.perform(pedido.cookie(tablet));
        }
        return enviar(pedido, tablet, json);
    }

    private long alumno(String nombre, String apellido, String dni, String email) throws Exception {
        return en(() -> {
            Long usuario = email == null ? null : usuarios.idDe(email).orElseThrow();
            base.jdbc().update("""
                    INSERT INTO alumno (nombre, apellido, celular, fecha_nacimiento, email, dni, usuario_id, estado)
                    VALUES (?, ?, '1155550000', '1995-01-01', ?, ?, ?, 'ACTIVO')""", nombre, apellido, email, dni, usuario);
            return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        });
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, Cookie cookie, String json) throws Exception {
        String host = pedido.buildRequest(new org.springframework.mock.web.MockServletContext()).getServerName();
        Cookie csrf = cookieCsrf(host);
        pedido.header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(cookie == null ? pedido.cookie(csrf) : pedido.cookie(csrf, cookie));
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
