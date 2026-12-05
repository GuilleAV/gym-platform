package com.gimnasio.identidad.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.Contrasenias;
import com.gimnasio.identidad.InvitacionesDePersonal;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.plataforma.ContextoGimnasio;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * La página "Bienvenido: elegí tu contraseña" de quien fue invitado al personal (paso 2B).
 *
 * <p>Los dos endpoints son públicos (la persona todavía no tiene contraseña), pero sin un token válido no hacen nada.
 * El token viaja en el cuerpo de un POST, nunca en la URL: así no queda en logs ni en el historial. En el enlace del
 * correo va después del {@code #}, que el navegador nunca manda al servidor.</p>
 */
@RestController
class BienvenidaController {

    private static final Map<String, Object> INVITACION_INVALIDA =
            Map.of("type", "about:blank", "title", "Not Found", "status", 404);

    private final InvitacionesDePersonal invitaciones;
    private final UserDetailsService detalles;
    private final FinalizadorDeIngreso finalizador;

    BienvenidaController(InvitacionesDePersonal invitaciones, UserDetailsService detalles, FinalizadorDeIngreso finalizador) {
        this.invitaciones = invitaciones;
        this.detalles = detalles;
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

    /** Para mostrar "Hola, Ana: elegí tu contraseña para entrar a Gym Norte". No gasta el token. */
    @PostMapping("/api/bienvenida/abrir")
    ResponseEntity<?> abrir(@RequestBody(required = false) Token cuerpo) {
        Optional<InvitacionesDePersonal.Invitado> invitado = invitaciones.abrir(cuerpo == null ? null : cuerpo.token());
        if (invitado.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(INVITACION_INVALIDA);
        }
        return ResponseEntity.ok(Map.of(
                "email", invitado.get().email(),
                "nombre", invitado.get().nombre(),
                "gimnasio", ContextoGimnasio.actual().nombre()));
    }

    /** Guarda la contraseña elegida, activa la cuenta y deja la sesión iniciada. */
    @PostMapping("/api/bienvenida/aceptar")
    ResponseEntity<?> aceptar(@RequestBody(required = false) Aceptar cuerpo, HttpServletRequest request,
            HttpServletResponse response) {
        if (cuerpo == null) {
            return ResponseEntity.badRequest().build();
        }
        // La contraseña se valida ANTES de gastar el token: si está mal, el enlace sigue sirviendo.
        if (!Contrasenias.largoValido(cuerpo.clave())) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("clave: " + ServicioUsuarios.mensajeDeLargo())));
        }
        Optional<String> email = invitaciones.aceptar(cuerpo.token(), cuerpo.clave());
        if (email.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(INVITACION_INVALIDA);
        }
        UserDetails usuario = detalles.loadUserByUsername(email.get());
        finalizador.finalizar(UsernamePasswordAuthenticationToken.authenticated(usuario.getUsername(), null,
                usuario.getAuthorities()), request, response);
        return ResponseEntity.noContent().build();
    }
}
