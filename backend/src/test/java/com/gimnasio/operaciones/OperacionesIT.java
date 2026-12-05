package com.gimnasio.operaciones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.plataforma.AltaDeGimnasios;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.conexiones.PoolsPorGimnasio;
import com.gimnasio.plataforma.ContextoPanel;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

/**
 * ADR-0011: lo que se hace al instalar o actualizar el sistema. Las tareas de consola, la migración de TODAS las
 * bases de gimnasio y la pregunta de Caddy antes de sacar un certificado HTTPS.
 */
@SpringBootTest(properties = {"gym.tarea-email=duenio@plataforma.com", "gym.tarea-nombre=Dueño",
        "gym.tarea-clave=clave-del-duenio"})
@AutoConfigureMockMvc
class OperacionesIT extends MysqlPlataformaContenedor {

    private static final String PANEL = "admin.localhost";

    @Autowired TareasDeConsola tareas;
    @Autowired AltaDeGimnasios altas;
    @Autowired ServicioSuperadmins superadmins;
    @Autowired JdbcTemplate catalogo;
    @Autowired MockMvc mvc;
    @Autowired BaseDelGimnasio base;
    @Autowired PoolsPorGimnasio pools;

    // ------------------------------------------------------------ migrar todos los gimnasios

    /**
     * El bug que corrige: un gimnasio creado desde el panel quedaba con el esquema con el que se creó. Al actualizar
     * el sistema (una migración nueva, como la V12), nadie lo migraba. Acá se simula un gimnasio "viejo": se le borra
     * la última migración y la tarea "migrar" tiene que volver a aplicarla.
     */
    @Test
    void laTareaMigrarPoneAlDiaUnGimnasioQueQuedoConElEsquemaViejo() throws Exception {
        GimnasioActual viejo = altas.darDeAlta("ops-viejo", "Ops Viejo", "ops-viejo.localhost");
        String base = "gym_%03d".formatted(viejo.id());
        String ultima = ultimaVersion(base);
        try (Connection root = conexionRoot(); Statement sql = root.createStatement()) {
            sql.execute("DROP TABLE `" + base + "`.solicitud_inscripcion, `" + base + "`.envio_formulario, `" + base
                    + "`.desafio_usado");
            sql.execute("DELETE FROM `" + base + "`.flyway_schema_history WHERE version = '" + ultima + "'");
        }
        assertThat(existeTabla(base, "solicitud_inscripcion")).isFalse();

        assertThat(tareas.ejecutar("migrar")).as("código de salida").isZero();

        assertThat(existeTabla(base, "solicitud_inscripcion")).isTrue();
        assertThat(ultimaVersion(base)).isEqualTo(ultima);
        assertThat(catalogo.queryForObject("SELECT version_esquema FROM gimnasio_conexion WHERE gimnasio_id = ?",
                String.class, viejo.id())).isEqualTo(ultima);
    }

    @Test
    void siUnGimnasioFallaSigueConLosDemasYTerminaConError() throws Exception {
        GimnasioActual roto = altas.darDeAlta("ops-roto", "Ops Roto", "ops-roto.localhost");
        GimnasioActual sano = altas.darDeAlta("ops-sano", "Ops Sano", "ops-sano.localhost");
        String baseRota = "gym_%03d".formatted(roto.id());
        String baseSana = "gym_%03d".formatted(sano.id());
        String ultima = ultimaVersion(baseSana);
        try (Connection root = conexionRoot(); Statement sql = root.createStatement()) {
            // Roto a propósito: alguien editó la historia de migraciones (el checksum no coincide).
            sql.execute("UPDATE `" + baseRota + "`.flyway_schema_history SET checksum = 1 WHERE version = '1'");
            // Sano pero atrasado: sin la última migración (sus tres tablas y su fila en la historia).
            sql.execute("DROP TABLE `" + baseSana + "`.solicitud_inscripcion, `" + baseSana + "`.envio_formulario, `"
                    + baseSana + "`.desafio_usado");
            sql.execute("DELETE FROM `" + baseSana + "`.flyway_schema_history WHERE version = '" + ultima + "'");
        }
        try {
            assertThat(tareas.ejecutar("migrar")).isEqualTo(1);
            assertThat(existeTabla(baseSana, "desafio_usado")).as("el sano se migró igual").isTrue();
        } finally {
            // Dejarlo como estaba: los otros tests corren "migrar" y esperan éxito.
            catalogo.update("UPDATE gimnasio_conexion SET estado = 'ERROR' WHERE gimnasio_id = ?", roto.id());
        }
    }

    /**
     * Restaurar un backup en un servidor nuevo trae las bases pero no los usuarios de MySQL de cada gimnasio (viven
     * en el servidor, no en la base). "migrar" los vuelve a crear con la clave guardada en el catálogo.
     */
    @Test
    void migrarVuelveACrearElUsuarioDeMysqlDeUnGimnasioSiFalta() throws Exception {
        GimnasioActual gym = altas.darDeAlta("ops-usuario", "Ops Usuario", "ops-usuario.localhost");
        String usuario = "gym_%03d_app".formatted(gym.id());
        try (Connection root = conexionRoot(); Statement sql = root.createStatement()) {
            sql.execute("DROP USER '" + usuario + "'@'%'");
        }
        pools.invalidar(gym.id());
        assertThatThrownBy(() -> ContextoGimnasio.ejecutarPara(gym,
                () -> base.jdbc().queryForObject("SELECT COUNT(*) FROM usuario", Integer.class)))
                .as("sin su usuario de MySQL, el gimnasio no puede conectarse").isNotNull();

        assertThat(tareas.ejecutar("migrar")).isZero();

        assertThat(ContextoGimnasio.ejecutarPara(gym,
                () -> base.jdbc().queryForObject("SELECT COUNT(*) FROM usuario", Integer.class))).isNotNull();
        try (Connection root = conexionRoot(); Statement sql = root.createStatement();
                var rs = sql.executeQuery("SHOW GRANTS FOR '" + usuario + "'@'%'")) {
            StringBuilder permisos = new StringBuilder();
            while (rs.next()) {
                permisos.append(rs.getString(1)).append('\n');
            }
            assertThat(permisos.toString()).as("solo datos y solo su base")
                    .contains("GRANT SELECT, INSERT, UPDATE, DELETE ON `gym\\_%03d`.*".formatted(gym.id()))
                    .doesNotContain("CREATE").doesNotContain("DROP");
        }
    }

    @Test
    void unaTareaDesconocidaTerminaConError() {
        assertThat(tareas.ejecutar("borrar-todo")).isEqualTo(1);
    }

    // ------------------------------------------------------------ crear el superadmin

    @Test
    void crearSuperadminCreaLaCuentaYNoPisaUnaExistente() throws Exception {
        assertThat(tareas.ejecutar("crear-superadmin")).isZero();
        String hash = catalogo.queryForObject("SELECT hash_clave FROM usuario_plataforma WHERE email = 'duenio@plataforma.com'",
                String.class);
        assertThat(hash).startsWith("$argon2id$");
        assertThat(ContextoPanel.ejecutarEnPanel(() -> superadmins.nombreDe("duenio@plataforma.com"))).contains("Dueño");

        assertThat(tareas.ejecutar("crear-superadmin")).isZero();
        assertThat(catalogo.queryForObject("SELECT hash_clave FROM usuario_plataforma WHERE email = 'duenio@plataforma.com'",
                String.class)).as("una segunda corrida no cambia la contraseña").isEqualTo(hash);
    }

    // ------------------------------------------------------------ HTTPS a pedido (Caddy)

    @Test
    void caddySoloPuedeSacarCertificadoParaElPanelYParaGimnasiosActivos() throws Exception {
        altas.darDeAlta("ops-tls", "Ops TLS", "ops-tls.localhost");
        permitido("ops-tls.localhost").andExpect(status().isOk());
        permitido("OPS-TLS.localhost").andExpect(status().isOk()); // da igual mayúsculas o minúsculas
        permitido(PANEL).andExpect(status().isOk());
        permitido("cualquiera.com").andExpect(status().isNotFound());
        permitido("").andExpect(status().isNotFound());
        mvc.perform(get("http://" + PANEL + "/api/panel/tls/permitido")).andExpect(status().isNotFound());

        GimnasioActual baja = altas.darDeAlta("ops-baja", "Ops Baja", "ops-baja.localhost");
        catalogo.update("UPDATE gimnasio SET estado = 'SUSPENDIDO' WHERE id = ?", baja.id());
        permitido("ops-baja.localhost").andExpect(status().isNotFound());
    }

    @Test
    void enElDominioDeUnGimnasioLaPreguntaNoExiste() throws Exception {
        altas.darDeAlta("ops-dom", "Ops Dom", "ops-dom.localhost");
        mvc.perform(get("http://ops-dom.localhost/api/panel/tls/permitido").param("domain", "ops-dom.localhost"))
                .andExpect(status().is4xxClientError());
    }

    // ------------------------------------------------------------ utilidades

    private org.springframework.test.web.servlet.ResultActions permitido(String dominio) throws Exception {
        return mvc.perform(get("http://" + PANEL + "/api/panel/tls/permitido").param("domain", dominio));
    }

    private String ultimaVersion(String base) throws Exception {
        try (Connection root = conexionRoot(); Statement sql = root.createStatement();
                var rs = sql.executeQuery("SELECT version FROM `" + base + "`.flyway_schema_history WHERE success = 1"
                        + " ORDER BY installed_rank DESC LIMIT 1")) {
            rs.next();
            return rs.getString(1);
        }
    }

    private boolean existeTabla(String base, String tabla) throws Exception {
        try (Connection root = conexionRoot(); Statement sql = root.createStatement();
                var rs = sql.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '" + base
                        + "' AND table_name = '" + tabla + "'")) {
            rs.next();
            return rs.getInt(1) == 1;
        }
    }
}
