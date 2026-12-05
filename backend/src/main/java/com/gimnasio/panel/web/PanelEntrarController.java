package com.gimnasio.panel.web;

import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.DisenadoresDePlataforma;
import com.gimnasio.panel.AltaConAdministrador;
import com.gimnasio.plataforma.AccesosDeSuperadmin;
import com.gimnasio.plataforma.Gimnasios;

import jakarta.servlet.http.HttpServletRequest;

/**
 * "Entrar a Gym X", del lado del panel (ADR-0003 §2): emite el pase y devuelve a qué dirección ir.
 *
 * <p>Este es el único lugar donde un id de gimnasio viene del navegador, y es a propósito: el superadmin tiene acceso
 * a todos, y el id solo sirve para emitir un pase que se canjea en el dominio de ESE gimnasio. Adentro del gimnasio,
 * el gimnasio sale del dominio, como siempre.</p>
 */
@RestController
class PanelEntrarController {

    private final Gimnasios gimnasios;
    private final AccesosDeSuperadmin accesos;
    private final DisenadoresDePlataforma disenadores;

    PanelEntrarController(Gimnasios gimnasios, AccesosDeSuperadmin accesos, DisenadoresDePlataforma disenadores) {
        this.gimnasios = gimnasios;
        this.accesos = accesos;
        this.disenadores = disenadores;
    }

    @PostMapping("/api/panel/gimnasios/{id}/entrar")
    ResponseEntity<?> entrar(@PathVariable long id, Authentication superadmin, HttpServletRequest request) {
        boolean disenador = PanelGimnasiosController.esDisenador(superadmin);
        // Un diseñador solo entra a los gimnasios asignados. Si no lo tiene asignado, responde igual que si no
        // existiera: no le confirmamos qué gimnasios hay.
        Optional<String> dominio = disenador && !disenadores.gimnasiosDe(superadmin.getName()).contains(id)
                ? Optional.empty()
                : gimnasios.dominioDeActivo(id);
        if (dominio.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("errores", java.util.List.of("gimnasio: no existe o no está activo")));
        }
        String token = accesos.emitir(id, superadmin.getName(), disenador ? "DISENADOR" : "SUPERADMIN");
        String base = new AltaConAdministrador.EsquemaYPuerto(request.getScheme(), request.getServerPort())
                .urlPara(dominio.get());
        return ResponseEntity.ok(Map.of("url", base + "/soporte#t=" + token));
    }
}
