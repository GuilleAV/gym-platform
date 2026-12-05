package com.gimnasio.plataforma.resolucion;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lo que pregunta Caddy antes de pedir un certificado HTTPS (ADR-0011): {@code GET /api/panel/tls/permitido?domain=x}
 * → 200 sí / 404 no.
 *
 * <p>Vive en el dominio del panel (Caddy lo llama por la red interna con ese nombre) y es público: solo dice si un
 * dominio es de un gimnasio, cosa que cualquiera ve entrando a ese dominio. Igual, el Caddyfile no lo deja pasar desde
 * internet.</p>
 */
@RestController
class PermisoDeCertificadoController {

    private final DominiosConCertificado dominios;

    PermisoDeCertificadoController(DominiosConCertificado dominios) {
        this.dominios = dominios;
    }

    @GetMapping("/api/panel/tls/permitido")
    ResponseEntity<Void> permitido(@RequestParam(required = false) String domain) {
        return domain != null && domain.length() <= 253 && dominios.permitido(domain)
                ? ResponseEntity.ok().build()
                : ResponseEntity.notFound().build();
    }
}
