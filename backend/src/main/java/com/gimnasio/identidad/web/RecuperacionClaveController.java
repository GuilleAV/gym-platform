package com.gimnasio.identidad.web;

import java.time.Duration;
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
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.identidad.codigo.ServicioCodigoPorCorreo;
import com.gimnasio.identidad.seguridad.LimitadorDeIntentos;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * "Olvidé mi contraseña" (ADR-0008 §3): el único uso del correo para entrar.
 *
 * <ul>
 *   <li>{@code POST /api/sesion/clave/olvide} {"email"} → <b>siempre</b> 202, exista o no el correo.</li>
 *   <li>{@code POST /api/sesion/clave/restablecer} {"email", "codigo", "clave"} → 204 y sesión iniciada;
 *       400 si la contraseña no es válida; 401 si el código es incorrecto o venció; 429 si está bloqueado.</li>
 * </ul>
 */
@RestController
class RecuperacionClaveController {

    /** Mismo cuerpo siempre: la respuesta no puede servir para averiguar qué correos están registrados. */
    private static final Map<String, Object> SOLICITADO =
            Map.of("estado", "Si el correo está registrado, te enviamos un código.");

    private final ServicioCodigoPorCorreo codigos;
    private final ServicioUsuarios usuarios;
    private final LimitadorDeIntentos limitador;
    private final FinalizadorDeIngreso finalizador;
    private final UserDetailsService detalles;

    RecuperacionClaveController(ServicioCodigoPorCorreo codigos, ServicioUsuarios usuarios, LimitadorDeIntentos limitador,
            FinalizadorDeIngreso finalizador, UserDetailsService detalles) {
        this.codigos = codigos;
        this.usuarios = usuarios;
        this.limitador = limitador;
        this.finalizador = finalizador;
        this.detalles = detalles;
    }

    record Solicitud(String email) {
    }

    record Restablecer(String email, String codigo, String clave) {

        @Override
        public String toString() {
            return "Restablecer[email=***, codigo=***, clave=***]";
        }
    }

    @PostMapping("/api/sesion/clave/olvide")
    ResponseEntity<?> olvide(@RequestBody(required = false) Solicitud solicitud) {
        if (solicitud == null || solicitud.email() == null || solicitud.email().isBlank()
                || solicitud.email().length() > 254 || !solicitud.email().contains("@")) {
            return ResponseEntity.badRequest().build();
        }
        codigos.solicitar(solicitud.email());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(SOLICITADO);
    }

    @PostMapping("/api/sesion/clave/restablecer")
    ResponseEntity<?> restablecer(@RequestBody(required = false) Restablecer cuerpo, HttpServletRequest request,
            HttpServletResponse response) {
        if (cuerpo == null || cuerpo.email() == null || cuerpo.email().isBlank() || cuerpo.codigo() == null
                || cuerpo.codigo().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        // La contraseña se valida ANTES de gastar el código: si está mal, el código sigue sirviendo.
        if (!Contrasenias.largoValido(cuerpo.clave())) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("clave: " + ServicioUsuarios.mensajeDeLargo())));
        }
        String email = ServicioUsuarios.normalizarEmail(cuerpo.email());
        String ip = request.getRemoteAddr();
        Optional<Duration> bloqueo = limitador.bloqueoVigente(email, ip);
        if (bloqueo.isPresent()) {
            return SesionController.demasiadosIntentos(bloqueo.get());
        }
        if (!codigos.verificar(email, cuerpo.codigo())) {
            limitador.registrarFallo(email, ip);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(SesionController.CREDENCIALES_INVALIDAS);
        }
        limitador.registrarExito(email);

        // El código solo se manda a usuarios ACTIVOS (ServicioCodigoPorCorreo.solicitar), así que existe.
        long usuarioId = usuarios.idDe(email).orElseThrow();
        usuarios.cambiarClave(usuarioId, cuerpo.clave());
        usuarios.cerrarSesionesDe(email); // las sesiones viejas (quizás robadas) dejan de servir
        UserDetails usuario = detalles.loadUserByUsername(email);
        if (!usuario.isEnabled()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(SesionController.CREDENCIALES_INVALIDAS);
        }
        finalizador.finalizar(UsernamePasswordAuthenticationToken.authenticated(usuario.getUsername(), null,
                usuario.getAuthorities()), request, response);
        return ResponseEntity.noContent().build();
    }
}
