package com.gimnasio.identidad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.gimnasio.identidad.codigo.ServicioCodigoPorCorreo;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** ADR-0008 §3: "Olvidé mi contraseña" con código por correo, de punta a punta con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RecuperacionClaveIT extends MysqlPlataformaContenedor {

    private static final String CLAVE_VIEJA = "vieja";
    private static final String NORTE = "rec-norte.localhost";
    private static final String SUR = "rec-sur.localhost";
    private static final Pattern SEIS_DIGITOS = Pattern.compile("\\b(\\d{6})\\b");
    private static final AtomicInteger IPS = new AtomicInteger(1);

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired ServicioCodigoPorCorreo codigos;
    @Autowired BaseDelGimnasio base;

    private GimnasioActual norte;
    private GimnasioActual sur;

    @BeforeAll
    void gimnasios() {
        norte = alta("rec-norte", "Rec Norte", NORTE);
        sur = alta("rec-sur", "Rec Sur", SUR);
    }

    @Test
    void alPedirloLlegaUnCorreoConElCodigoParaCambiarLaContrasenia() throws Exception {
        crearUsuario(norte, "ana@correo.com");

        olvide(NORTE, "ana@correo.com").andExpect(status().isAccepted());

        Correo correo = CorreosEnMemoria.ultimoPara("ana@correo.com").orElseThrow();
        assertThat(correo.asunto()).matches("\\d{6} es tu código para cambiar la contraseña de Rec Norte");
        assertThat(correo.texto()).contains(codigoDe(correo)).contains("10 minutos");
        assertThat(correo.nombreRemitente()).as("el De: muestra el gimnasio (BUG-014)").isEqualTo("Rec Norte");
    }

    @Test
    void laRespuestaEsIgualExistaONoElCorreoYSoloSeEnviaSiExiste() throws Exception {
        crearUsuario(norte, "existe@correo.com");

        String existe = olvide(NORTE, "existe@correo.com").andReturn().getResponse().getContentAsString();
        String noExiste = olvide(NORTE, "fantasma@correo.com").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();

        assertThat(noExiste).isEqualTo(existe);
        assertThat(CorreosEnMemoria.para("fantasma@correo.com")).isEmpty();
    }

    @Test
    void conElCodigoEligeUnaContraseniaNuevaYQuedaAdentro() throws Exception {
        crearUsuario(norte, "bruno@correo.com");
        olvide(NORTE, "bruno@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("bruno@correo.com").orElseThrow());

        MvcResult adentro = restablecer(NORTE, "bruno@correo.com", codigo, "nueva", nuevaIp())
                .andExpect(status().isNoContent()).andReturn();

        mvc.perform(get("http://" + NORTE + "/api/sesion/yo").cookie(adentro.getResponse().getCookie("__Host-SESION")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("bruno@correo.com"));
        ingresar(NORTE, "bruno@correo.com", "nueva").andExpect(status().isNoContent());
        ingresar(NORTE, "bruno@correo.com", CLAVE_VIEJA).andExpect(status().isUnauthorized());
    }

    @Test
    void elMismoCodigoNoSirveDosVeces() throws Exception {
        crearUsuario(norte, "caro@correo.com");
        olvide(NORTE, "caro@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("caro@correo.com").orElseThrow());

        restablecer(NORTE, "caro@correo.com", codigo, "primera", nuevaIp()).andExpect(status().isNoContent());
        restablecer(NORTE, "caro@correo.com", codigo, "segunda", nuevaIp()).andExpect(status().isUnauthorized());
    }

    @Test
    void unaContraseniaMuyCortaDa400YNoGastaElCodigo() throws Exception {
        crearUsuario(norte, "dani@correo.com");
        olvide(NORTE, "dani@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("dani@correo.com").orElseThrow());

        restablecer(NORTE, "dani@correo.com", codigo, "123", nuevaIp())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("clave")));
        restablecer(NORTE, "dani@correo.com", codigo, "1234", nuevaIp()).andExpect(status().isNoContent());
    }

    @Test
    void conUnCodigoIncorrectoDa401YConMuchosLaCuentaSeBloquea() throws Exception {
        crearUsuario(norte, "eli@correo.com");
        olvide(NORTE, "eli@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("eli@correo.com").orElseThrow());
        String ip = nuevaIp();
        for (int i = 0; i < 5; i++) {
            restablecer(NORTE, "eli@correo.com", otroCodigo(codigo), "nueva", ip).andExpect(status().isUnauthorized());
        }

        restablecer(NORTE, "eli@correo.com", codigo, "nueva", ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void cambiarLaContraseniaCierraLasSesionesViejas() throws Exception {
        crearUsuario(norte, "fede@correo.com");
        Cookie vieja = ingresar(NORTE, "fede@correo.com", CLAVE_VIEJA).andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("__Host-SESION");
        olvide(NORTE, "fede@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("fede@correo.com").orElseThrow());

        restablecer(NORTE, "fede@correo.com", codigo, "nueva", nuevaIp()).andExpect(status().isNoContent());

        mvc.perform(get("http://" + NORTE + "/api/sesion/yo").cookie(vieja)).andExpect(status().isUnauthorized());
    }

    @Test
    void despuesDeCincoIntentosElCodigoQuedaAnulado() throws Exception {
        crearUsuario(norte, "gabi@correo.com");
        olvide(NORTE, "gabi@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("gabi@correo.com").orElseThrow());

        // Directo al servicio: por HTTP, el límite por cuenta (429) se activaría antes.
        for (int i = 0; i < 5; i++) {
            assertThat(enGimnasio(norte, () -> codigos.verificar("gabi@correo.com", otroCodigo(codigo)))).isFalse();
        }
        assertThat(enGimnasio(norte, () -> codigos.verificar("gabi@correo.com", codigo))).isFalse();
    }

    @Test
    void noSeMandaOtroAntesDeUnMinutoYComoMaximoCincoPorHora() throws Exception {
        crearUsuario(norte, "hugo@correo.com");
        olvide(NORTE, "hugo@correo.com");
        olvide(NORTE, "hugo@correo.com").andExpect(status().isAccepted());
        assertThat(CorreosEnMemoria.para("hugo@correo.com")).as("no manda un segundo antes del minuto").hasSize(1);

        for (int i = 0; i < 6; i++) {
            hacerPasarMinutos(norte, "hugo@correo.com", 2);
            olvide(NORTE, "hugo@correo.com");
        }
        assertThat(CorreosEnMemoria.para("hugo@correo.com")).hasSize(5);
    }

    @Test
    void unCodigoVencidoNoSirve() throws Exception {
        crearUsuario(norte, "ines@correo.com");
        olvide(NORTE, "ines@correo.com");
        String codigo = codigoDe(CorreosEnMemoria.ultimoPara("ines@correo.com").orElseThrow());
        hacerPasarMinutos(norte, "ines@correo.com", 11);

        restablecer(NORTE, "ines@correo.com", codigo, "nueva", nuevaIp()).andExpect(status().isUnauthorized());
    }

    @Test
    void unUsuarioSuspendidoNoRecibeCodigo() throws Exception {
        crearUsuario(norte, "juli@correo.com");
        enGimnasio(norte, () -> base.jdbc().update("UPDATE usuario SET estado = 'SUSPENDIDO' WHERE email = 'juli@correo.com'"));

        olvide(NORTE, "juli@correo.com").andExpect(status().isAccepted());

        assertThat(CorreosEnMemoria.para("juli@correo.com")).isEmpty();
    }

    @Test
    void elCodigoDeUnGimnasioNoSirveEnOtro() throws Exception {
        crearUsuario(norte, "kai@correo.com");
        crearUsuario(sur, "kai@correo.com");
        olvide(NORTE, "kai@correo.com");
        String codigoNorte = codigoDe(CorreosEnMemoria.ultimoPara("kai@correo.com").orElseThrow());

        restablecer(SUR, "kai@correo.com", codigoNorte, "nueva", nuevaIp()).andExpect(status().isUnauthorized());
    }

    @Test
    void datosIncompletosDan400() throws Exception {
        olvide(NORTE, "no-es-un-correo").andExpect(status().isBadRequest());
        restablecer(NORTE, "ana@correo.com", "", "nueva", nuevaIp()).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------- utilidades

    private ResultActions olvide(String host, String email) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/sesion/clave/olvide")
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions restablecer(String host, String email, String codigo, String clave, String ip) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/sesion/clave/restablecer")
                .with(pedido -> {
                    pedido.setRemoteAddr(ip);
                    return pedido;
                })
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"codigo\":\"" + codigo + "\",\"clave\":\"" + clave + "\"}"));
    }

    private ResultActions ingresar(String host, String email, String clave) throws Exception {
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(post("http://" + host + "/api/sesion/ingresar")
                .with(pedido -> {
                    pedido.setRemoteAddr(nuevaIp());
                    return pedido;
                })
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"clave\":\"" + clave + "\"}"));
    }

    private Cookie cookieCsrf(String host) throws Exception {
        return mvc.perform(get("http://" + host + "/api/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private static String codigoDe(Correo correo) {
        Matcher m = SEIS_DIGITOS.matcher(correo.asunto());
        assertThat(m.find()).as("el asunto trae el código").isTrue();
        return m.group(1);
    }

    /** Un código de 6 dígitos distinto del correcto. */
    private static String otroCodigo(String codigo) {
        return String.format("%06d", (Integer.parseInt(codigo) + 1) % 1_000_000);
    }

    /** Mueve hacia atrás la fecha de los códigos del usuario: simula que pasaron N minutos. */
    private void hacerPasarMinutos(GimnasioActual gimnasio, String email, int minutos) throws Exception {
        long ms = minutos * 60_000L;
        enGimnasio(gimnasio, () -> base.jdbc().update("""
                UPDATE codigo_ingreso c JOIN usuario u ON u.id = c.usuario_id
                SET c.creado_ms = c.creado_ms - ?, c.expira_ms = c.expira_ms - ? WHERE u.email = ?
                """, ms, ms, email));
    }

    private static String nuevaIp() {
        return "10.3." + (IPS.get() / 250) + "." + (IPS.getAndIncrement() % 250 + 1);
    }

    private void crearUsuario(GimnasioActual gimnasio, String email) throws Exception {
        enGimnasio(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste(email, "Usuario de prueba", CLAVE_VIEJA);
            return null;
        });
    }

    private GimnasioActual alta(String slug, String nombre, String host) {
        ResultadoAlta resultado = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(host)));
        return new GimnasioActual(resultado.gimnasioId(), slug, nombre, ZoneId.of("UTC"));
    }

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
