package com.gimnasio.identidad.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.InvitacionesDePersonal;
import com.gimnasio.identidad.ServicioPersonal;
import com.gimnasio.identidad.ServicioUsuarios;

import jakarta.servlet.http.HttpServletRequest;

/**
 * El personal del gimnasio (paso 3). Solo para ADMINISTRADOR (lo exige {@code SeguridadConfig}); el superadmin que
 * entró con "Entrar a Gym X" también tiene ese rol.
 */
@RestController
class PersonalController {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final ServicioPersonal personal;
    private final ServicioUsuarios usuarios;

    PersonalController(ServicioPersonal personal, ServicioUsuarios usuarios) {
        this.personal = personal;
        this.usuarios = usuarios;
    }

    record Invitacion(String email, String nombre, String rol) {

        List<String> errores() {
            List<String> errores = new ArrayList<>();
            if (email == null || email.strip().length() > 254 || !EMAIL.matcher(email.strip()).matches()) {
                errores.add("email: un correo válido");
            }
            if (nombre == null || nombre.isBlank() || nombre.strip().length() > 150) {
                errores.add("nombre: obligatorio, hasta 150 caracteres");
            }
            if (rol == null || rol.isBlank()) {
                errores.add("rol: obligatorio");
            }
            return errores;
        }
    }

    @GetMapping("/api/personal")
    Map<String, Object> listar() {
        return Map.of("miembros", personal.listar(), "roles", personal.rolesInvitables());
    }

    @PostMapping("/api/personal/invitar")
    ResponseEntity<?> invitar(@RequestBody(required = false) Invitacion pedido, Authentication quien,
            HttpServletRequest request) {
        if (pedido == null) {
            return errores(HttpStatus.BAD_REQUEST, List.of("cuerpo: falta el pedido"));
        }
        List<String> errores = pedido.errores();
        if (!errores.isEmpty()) {
            return errores(HttpStatus.BAD_REQUEST, errores);
        }
        try {
            personal.invitar(pedido.email().strip(), pedido.nombre(), pedido.rol(), actor(quien), urlBase(request));
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("invitacionEnviada", true));
        } catch (ServicioPersonal.RolNoInvitable e) {
            return errores(HttpStatus.BAD_REQUEST, List.of("rol: " + e.getMessage()));
        } catch (InvitacionesDePersonal.CuentaExistente e) {
            return errores(HttpStatus.CONFLICT, List.of("email: " + e.getMessage()));
        }
    }

    @PostMapping("/api/personal/{id}/reenviar")
    ResponseEntity<?> reenviar(@PathVariable long id, Authentication quien, HttpServletRequest request) {
        return switch (personal.reenviar(id, actor(quien), urlBase(request))) {
            case ENVIADO -> ResponseEntity.noContent().build();
            case NO_EXISTE -> errores(HttpStatus.NOT_FOUND, List.of("id: no es del personal de este gimnasio"));
            case NO_CORRESPONDE -> errores(HttpStatus.CONFLICT, List.of("id: ya aceptó la invitación"));
            case ESPERAR -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "60")
                    .body(Map.of("errores", List.of("id: esperá un minuto antes de reenviar")));
        };
    }

    private String actor(Authentication quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }

    private static ResponseEntity<Map<String, Object>> errores(HttpStatus estado, List<String> errores) {
        return ResponseEntity.status(estado).body(Map.of("errores", errores));
    }

    /** https://dominio-por-el-que-entró (ya validado como dominio de ESTE gimnasio). */
    private static String urlBase(HttpServletRequest request) {
        int puerto = request.getServerPort();
        boolean estandar = ("http".equals(request.getScheme()) && puerto == 80) || ("https".equals(request.getScheme()) && puerto == 443);
        return request.getScheme() + "://" + request.getServerName() + (estandar ? "" : ":" + puerto);
    }
}
