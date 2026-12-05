package com.gimnasio.plataforma.resolucion;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * El dominio del panel de la plataforma (ADR-0003 §1).
 *
 * @param host dominio donde se atiende el panel del superadmin, por ejemplo {@code admin.localhost} en desarrollo o
 *             {@code admin.<dominio-de-la-plataforma>} en producción. Vacío = sin panel.
 */
@ConfigurationProperties("gym.panel")
public record PropiedadesPanel(String host) {
}
