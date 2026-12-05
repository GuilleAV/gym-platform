package com.gimnasio.identidad.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.Contrasenias;
import com.gimnasio.identidad.DisenadoresDePlataforma;
import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.identidad.ServicioUsuarios;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * "Elegí tu contraseña" de quien fue invitado al panel (un diseñador de la plataforma, ADR-0009 §5). Igual que la
 * bienvenida del personal de un gimnasio, pero en el dominio del panel y con la cuenta en el catálogo.
 */
@RestController
class PanelBienvenidaController {

    private static final Map<String, Object> INVITACION_INVALIDA =
            Map.of("type", "about:blank", "title", "Not Found", "status", 404);

    private final DisenadoresDePlataforma disenadores;
    private final ServicioSuperadmins cuentas;
    private final FinalizadorDeIngreso finalizador;

    PanelBienvenidaController(DisenadoresDePlataforma disenadores, ServicioSuperadmins cuentas, FinalizadorDeIngreso finalizador) {
        this.disenadores = disenadores;
        this.cuentas = cuentas;
        this.finalizador = finalizador;
    }

    record Token(String token) {
        @Override
        public String toString() {
            return "Token[***]";
        }
    }

    record Aceptar(String token, String clave) {
        @Override
        public String toString() {
            return "Aceptar[token=***, clave=***]";
        }
    }

    @PostMapping("/api/panel/bienvenida/abrir")
    ResponseEntity<?> abrir(@RequestBody(required = false) Token cuerpo) {
        Optional<String[]> invitado = disenadores.abrir(cuerpo == null ? null : cuerpo.token());
        return invitado.<ResponseEntity<?>>map(datos -> ResponseEntity.ok(Map.of(
                        "email", datos[0], "nombre", datos[1], "gimnasio", "el panel de la plataforma")))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(INVITACION_INVALIDA));
    }

    @PostMapping("/api/panel/bienvenida/aceptar")
    ResponseEntity<?> aceptar(@RequestBody(required = false) Aceptar cuerpo, HttpServletRequest request,
            HttpServletResponse response) {
        if (cuerpo == null) {
            return ResponseEntity.badRequest().build();
        }
        if (!Contrasenias.largoValido(cuerpo.clave())) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("clave: " + ServicioUsuarios.mensajeDeLargo())));
        }
        Optional<String> email = disenadores.aceptar(cuerpo.token(), cuerpo.clave());
        if (email.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(INVITACION_INVALIDA);
        }
        UserDetails cuenta = cuentas.cargar(email.get());
        finalizador.finalizarEnPanel(UsernamePasswordAuthenticationToken.authenticated(cuenta.getUsername(), null,
                cuenta.getAuthorities()), request, response);
        return ResponseEntity.noContent().build();
    }
}
