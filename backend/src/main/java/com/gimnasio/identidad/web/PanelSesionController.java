package com.gimnasio.identidad.web;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.Contrasenias;
import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.identidad.seguridad.LimitadorDeIntentos;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Ingreso al panel de la plataforma (ADR-0003, con el ingreso del ADR-0008): correo y contraseña.
 *
 * <p>Solo responde en el dominio del panel: la cadena de seguridad de los gimnasios deniega {@code /api/panel/**}.
 * Tiene su propio {@link AuthenticationManager}, que busca la cuenta en el catálogo y nunca en la base de un
 * gimnasio: el administrador de un gimnasio no puede entrar al panel con su contraseña.</p>
 *
 * <p>Las mismas protecciones que el ingreso a un gimnasio: límite de intentos (en el catálogo), mensaje único
 * exista o no el correo, nuevo ID de sesión y nuevo token CSRF al entrar.</p>
 */
@RestController
class PanelSesionController {

    private final AuthenticationManager autenticacion;
    private final FinalizadorDeIngreso finalizador;
    private final ServicioSuperadmins superadmins;
    private final LimitadorDeIntentos limitador;

    PanelSesionController(ServicioSuperadmins superadmins, PasswordEncoder codificador, FinalizadorDeIngreso finalizador,
            LimitadorDeIntentos limitador) {
        DaoAuthenticationProvider proveedor = new DaoAuthenticationProvider(superadmins::cargar);
        proveedor.setPasswordEncoder(codificador);
        this.autenticacion = new ProviderManager(proveedor);
        this.finalizador = finalizador;
        this.superadmins = superadmins;
        this.limitador = limitador;
    }

    @GetMapping("/api/panel/sesion/csrf")
    ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken(); // pedir el valor fuerza a generarlo y escribir la cookie
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/panel/sesion/ingresar")
    ResponseEntity<?> ingresar(@RequestBody SesionController.Credenciales credenciales, HttpServletRequest request,
            HttpServletResponse response) {
        if (credenciales == null || credenciales.email() == null || credenciales.email().isBlank()
                || credenciales.clave() == null || credenciales.clave().length() > Contrasenias.LARGO_MAXIMO) {
            return ResponseEntity.badRequest().build();
        }
        String email = ServicioUsuarios.normalizarEmail(credenciales.email());
        String ip = request.getRemoteAddr();

        Optional<Duration> bloqueo = limitador.bloqueoVigente(email, ip);
        if (bloqueo.isPresent()) {
            return SesionController.demasiadosIntentos(bloqueo.get());
        }
        Authentication autenticado;
        try {
            autenticado = autenticacion.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email,
                    credenciales.clave()));
        } catch (AuthenticationException e) {
            limitador.registrarFallo(email, ip);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(SesionController.CREDENCIALES_INVALIDAS);
        }
        limitador.registrarExito(email);
        finalizador.finalizarEnPanel(autenticado, request, response);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/panel/sesion/yo")
    Map<String, Object> yo(Authentication autenticado) {
        return Map.of(
                "email", autenticado.getName(),
                "nombre", superadmins.nombreDe(autenticado.getName()).orElse(""),
                "roles", autenticado.getAuthorities().stream().map(a -> a.getAuthority().replaceFirst("^ROLE_", "")).toList());
    }
}
