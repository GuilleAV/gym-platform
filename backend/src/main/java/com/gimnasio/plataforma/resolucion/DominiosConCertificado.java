package com.gimnasio.plataforma.resolucion;

import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * ¿Le sacamos un certificado HTTPS a este dominio? (ADR-0011, HTTPS "a pedido" de Caddy).
 *
 * <p>Caddy pide el certificado de un dominio la primera vez que alguien entra por él. Antes pregunta acá: si
 * respondiera que sí a cualquiera, un atacante podría apuntar mil dominios a nuestro servidor y hacernos pedir mil
 * certificados (Let's Encrypt nos bloquearía). Solo valen el dominio del panel y los de gimnasios ACTIVOS.</p>
 */
@Component
class DominiosConCertificado {

    private final CatalogoDominios catalogo;
    private final Optional<String> hostDelPanel;

    DominiosConCertificado(CatalogoDominios catalogo, PropiedadesPanel panel) {
        this.catalogo = catalogo;
        this.hostDelPanel = panel.host() == null ? Optional.empty() : NormalizadorHost.normalizar(panel.host());
    }

    boolean permitido(String dominio) {
        Optional<String> host = NormalizadorHost.normalizar(dominio);
        return host.isPresent() && (host.equals(hostDelPanel) || catalogo.buscarPorHost(host.get()).isPresent());
    }
}
