package com.gimnasio.identidad.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.plataforma.ContextoPanel;

/**
 * Perfil demo: crea la cuenta de superadmin para entrar al panel de la plataforma ({@code admin.localhost}), con la
 * misma clave de demo que los administradores de ejemplo ({@code GYM_DEMO_CLAVE} del .env).
 *
 * <p>Fuera del perfil demo no hay {@code gym.demo.superadmin} y no hace nada. En una instalación real el
 * superadmin se crea con un comando de consola (ADR-0003 §3), pendiente.</p>
 */
@Component
@Order(30)
@EnableConfigurationProperties(SuperadminDemo.Propiedades.class)
class SuperadminDemo implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(SuperadminDemo.class);

    @ConfigurationProperties("gym.demo")
    record Propiedades(String clave, Superadmin superadmin) {

        record Superadmin(String email, String nombre) {
        }

        @Override
        public String toString() {
            return "Propiedades[clave=***, superadmin=" + superadmin + "]";
        }
    }

    private final Propiedades propiedades;
    private final ServicioSuperadmins superadmins;

    SuperadminDemo(Propiedades propiedades, ServicioSuperadmins superadmins) {
        this.propiedades = propiedades;
        this.superadmins = superadmins;
    }

    @Override
    public void run(ApplicationArguments argumentos) throws Exception {
        Propiedades.Superadmin cuenta = propiedades.superadmin();
        if (cuenta == null || cuenta.email() == null || cuenta.email().isBlank()) {
            return;
        }
        if (propiedades.clave() == null || propiedades.clave().isBlank()) {
            LOG.warn("Perfil demo sin GYM_DEMO_CLAVE: no se crea el superadmin de ejemplo");
            return;
        }
        ContextoPanel.ejecutarEnPanel(() -> {
            superadmins.crearSiNoExiste(cuenta.email(), cuenta.nombre(), propiedades.clave());
            return null;
        });
        LOG.info("Superadmin de demo listo: {} (panel en el dominio de gym.panel.host)", cuenta.email());
    }
}
