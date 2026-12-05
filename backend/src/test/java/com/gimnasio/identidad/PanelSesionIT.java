package com.gimnasio.identidad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.BaseDelPanel;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.ContextoPanel;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/** ADR-0003: el superadmin entra al panel de la plataforma (admin.localhost), con MySQL real. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PanelSesionIT extends MysqlPlataformaContenedor {

    /** El valor por defecto de gym.panel.host (application.yml). */
    private static final String PANEL = "admin.localhost";
    private static final String GYM = "panel-gym.localhost";
    private static final String SUPERADMIN = "jefe@plataforma.com";
    private static final String CLAVE = "clave-del-superadmin";

    @Autowired MockMvc mvc;
    @Autowired ServicioSuperadmins superadmins;
    @Autowired ServicioUsuarios usuarios;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired BaseDelGimnasio base;
    @Autowired BaseDelPanel panel;
    @Autowired JdbcTemplate catalogo;

    private GimnasioActual gimnasio;

    @BeforeAll
    void preparar() throws Exception {
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste(SUPERADMIN, "Jefe", CLAVE);
            superadmins.crearSiNoExiste("bloqueable@plataforma.com", "Bloqueable", CLAVE);
            return null;
        });
        ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio("panel-gym", "Panel Gym", List.of(GYM)));
        gimnasio = new GimnasioActual(alta.gimnasioId(), "panel-gym", "Panel Gym", ZoneId.of("UTC"));
        ContextoGimnasio.ejecutarPara(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste("admin@panel-gym.com", "Admin", CLAVE);
            usuarios.asignarRol("admin@panel-gym.com", "ADMINISTRADOR");
            // Mismo correo que el superadmin, pero cuenta DEL GIMNASIO: no tiene nada que ver con la del panel.
            usuarios.crearActivoSiNoExiste(SUPERADMIN, "Homónimo en el gimnasio", "otra-clave-distinta");
            return null;
        });
    }

    // ------------------------------------------------------------------ ingreso

    @Test
    void elSuperadminEntraAlPanelConCorreoYContrasenia() throws Exception {
        Cookie sesion = entrarAlPanel(SUPERADMIN, CLAVE);

        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo").cookie(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(SUPERADMIN))
                .andExpect(jsonPath("$.nombre").value("Jefe"))
                .andExpect(jsonPath("$.roles[0]").value("SUPERADMIN"));
    }

    @Test
    void conClaveIncorrectaOCorreoInexistenteResponde401ConElMismoMensaje() throws Exception {
        String malaClave = ingresarAlPanel(SUPERADMIN, "incorrecta").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String inexistente = ingresarAlPanel("nadie@plataforma.com", CLAVE).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(malaClave).isEqualTo(inexistente);
    }

    @Test
    void elAdministradorDeUnGimnasioNoPuedeEntrarAlPanelConSuClave() throws Exception {
        ingresarAlPanel("admin@panel-gym.com", CLAVE).andExpect(status().isUnauthorized());
        // El homónimo del gimnasio tampoco: el panel solo mira el catálogo.
        ingresarAlPanel(SUPERADMIN, "otra-clave-distinta").andExpect(status().isUnauthorized());
    }

    @Test
    void despuesDe5FallosElIngresoAlPanelQuedaBloqueadoYSeCuentaEnElCatalogo() throws Exception {
        for (int i = 0; i < 5; i++) {
            ingresarAlPanel("bloqueable@plataforma.com", "incorrecta").andExpect(status().isUnauthorized());
        }
        ingresarAlPanel("bloqueable@plataforma.com", CLAVE)
                .andExpect(status().isTooManyRequests())
                .andExpect(result -> assertThat(result.getResponse().getHeader("Retry-After")).isNotNull());
        Integer filas = ContextoPanel.ejecutarEnPanel(() -> panel.jdbc().queryForObject(
                "SELECT COUNT(*) FROM intento_ingreso WHERE tipo = 'CUENTA'", Integer.class));
        assertThat(filas).as("los fallos del panel se guardan en el catálogo").isPositive();
    }

    @Test
    void laSesionDelPanelSeGuardaEnElCatalogoYNoEnLaBaseDeUnGimnasio() throws Exception {
        int enGimnasioAntes = ContextoGimnasio.ejecutarPara(gimnasio,
                () -> base.jdbc().queryForObject("SELECT COUNT(*) FROM sesion WHERE PRINCIPAL_NAME = ?", Integer.class, SUPERADMIN));

        entrarAlPanel(SUPERADMIN, CLAVE);

        assertThat(catalogo.queryForObject("SELECT COUNT(*) FROM sesion WHERE PRINCIPAL_NAME = ?", Integer.class, SUPERADMIN))
                .isPositive();
        assertThat(ContextoGimnasio.ejecutarPara(gimnasio,
                () -> base.jdbc().queryForObject("SELECT COUNT(*) FROM sesion WHERE PRINCIPAL_NAME = ?", Integer.class, SUPERADMIN)))
                .isEqualTo(enGimnasioAntes);
    }

    @Test
    void laContraseniaSeGuardaConArgon2idYLaBaseRechazaOtraCosa() throws Exception {
        String hash = catalogo.queryForObject("SELECT hash_clave FROM usuario_plataforma WHERE email = ?", String.class, SUPERADMIN);
        assertThat(hash).startsWith("$argon2id$").doesNotContain(CLAVE);
        assertThatThrownBy(() -> catalogo.update(
                "INSERT INTO usuario_plataforma (email, nombre, hash_clave) VALUES ('texto@plano.com', 'X', 'clave-en-texto')"))
                .hasMessageContaining("ck_usuario_plataforma_hash");
    }

    @Test
    void crearloDosVecesNoCambiaLaContrasenia() throws Exception {
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste(SUPERADMIN, "Jefe", "otra-clave-cualquiera");
            return null;
        });
        entrarAlPanel(SUPERADMIN, CLAVE);
    }

    @Test
    void cerrarSesionEnElPanelLaInvalida() throws Exception {
        Cookie sesion = entrarAlPanel(SUPERADMIN, CLAVE);
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        mvc.perform(post("http://" + PANEL + "/api/panel/sesion/salir").cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());
        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo").cookie(sesion)).andExpect(status().isUnauthorized());
    }

    // --------------------------------------------------------- separación de dominios

    @Test
    void sinSesionElPanelNoMuestraNada() throws Exception {
        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo")).andExpect(status().isUnauthorized());
    }

    @Test
    void enElDominioDelPanelNoExistenLosEndpointsDeLosGimnasios() throws Exception {
        Cookie sesion = entrarAlPanel(SUPERADMIN, CLAVE);
        mvc.perform(get("http://" + PANEL + "/api/inscripciones").cookie(sesion)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + PANEL + "/api/sesion/yo").cookie(sesion)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + PANEL + "/api/gimnasio")).andExpect(status().isUnauthorized());
    }

    @Test
    void enElDominioDeUnGimnasioNoExistenLosEndpointsDelPanel() throws Exception {
        Cookie csrf = csrf(GYM, "/api/sesion/csrf");
        mvc.perform(post("http://" + GYM + "/api/panel/sesion/ingresar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + SUPERADMIN + "\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isUnauthorized());
        Cookie adminGym = entrarAlGimnasio("admin@panel-gym.com", CLAVE);
        mvc.perform(get("http://" + GYM + "/api/panel/sesion/yo").cookie(adminGym)).andExpect(status().isForbidden());
    }

    @Test
    void laSesionDelPanelNoSirveEnUnGimnasioNiAlReves() throws Exception {
        Cookie delPanel = entrarAlPanel(SUPERADMIN, CLAVE);
        Cookie delGimnasio = entrarAlGimnasio("admin@panel-gym.com", CLAVE);

        mvc.perform(get("http://" + GYM + "/api/sesion/yo").cookie(delPanel)).andExpect(status().isUnauthorized());
        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo").cookie(delGimnasio)).andExpect(status().isUnauthorized());
        // Y las dos siguen funcionando en su lugar.
        mvc.perform(get("http://" + PANEL + "/api/panel/sesion/yo").cookie(delPanel)).andExpect(status().isOk());
        mvc.perform(get("http://" + GYM + "/api/sesion/yo").cookie(delGimnasio)).andExpect(status().isOk());
    }

    @Test
    void elCodigoDelPanelNoCorreFueraDelPanel() {
        assertThatThrownBy(() -> panel.jdbc()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ContextoGimnasio.ejecutarPara(gimnasio, () -> ContextoPanel.ejecutarEnPanel(() -> null)))
                .as("un request no puede ser de un gimnasio y del panel a la vez")
                .isInstanceOf(IllegalStateException.class);
    }

    // -------------------------------------------------------------------- utilidades

    private ResultActions ingresarAlPanel(String email, String clave) throws Exception {
        Cookie csrf = csrf(PANEL, "/api/panel/sesion/csrf");
        return mvc.perform(post("http://" + PANEL + "/api/panel/sesion/ingresar").cookie(csrf)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"clave\":\"" + clave + "\"}"));
    }

    private Cookie entrarAlPanel(String email, String clave) throws Exception {
        Cookie sesion = ingresarAlPanel(email, clave).andExpect(status().isNoContent()).andReturn().getResponse()
                .getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private Cookie entrarAlGimnasio(String email, String clave) throws Exception {
        Cookie csrf = csrf(GYM, "/api/sesion/csrf");
        Cookie sesion = mvc.perform(post("http://" + GYM + "/api/sesion/ingresar").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"clave\":\"" + clave + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private Cookie csrf(String host, String ruta) throws Exception {
        return mvc.perform(get("http://" + host + ruta)).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }
}
