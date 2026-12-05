package com.gimnasio.identidad.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.plataforma.AccesosDeSuperadmin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * "Entrar a Gym X", del lado del gimnasio (ADR-0003 §2): canjea el pase emitido en el panel por una sesión en la
 * base de este gimnasio.
 *
 * <p>La sesión es del superadmin, con acceso total (rol SUPERADMIN y ADMINISTRADOR), pero <b>no</b> se crea ningún
 * usuario en el gimnasio: en la sesión y en la auditoría figura como {@code superadmin:<correo>}. Y queda atada a
 * este gimnasio como cualquier otra sesión: en otro dominio no sirve.</p>
 */
@RestController
class SoporteController {

    /** Cómo se llama el superadmin adentro de un gimnasio (en la sesión y en la auditoría). */
    static final String PREFIJO = "superadmin:";

    private static final Map<String, Object> PASE_INVALIDO =
            Map.of("type", "about:blank", "title", "Not Found", "status", 404);

    private final AccesosDeSuperadmin accesos;
    private final FinalizadorDeIngreso finalizador;
    private final Auditoria auditoria;

    SoporteController(AccesosDeSuperadmin accesos, FinalizadorDeIngreso finalizador, Auditoria auditoria) {
        this.accesos = accesos;
        this.finalizador = finalizador;
        this.auditoria = auditoria;
    }

    record Pase(String token) {
        @Override
        public String toString() {
            return "Pase[***]";
        }
    }

    @PostMapping("/api/soporte/canjear")
    ResponseEntity<?> canjear(@RequestBody(required = false) Pase pase, HttpServletRequest request,
            HttpServletResponse response) {
        Optional<String> superadmin = accesos.canjear(pase == null ? null : pase.token());
        if (superadmin.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(PASE_INVALIDO);
        }
        String quien = PREFIJO + superadmin.get();
        auditoria.registrar(quien, "INGRESO_SUPERADMIN", "sesion", null, null);
        finalizador.finalizar(UsernamePasswordAuthenticationToken.authenticated(quien, null, List.of(
                new SimpleGrantedAuthority("ROLE_" + ServicioSuperadmins.ROL),
                new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))), request, response);
        return ResponseEntity.noContent().build();
    }
}
