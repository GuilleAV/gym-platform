package com.gimnasio.identidad.web;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.Contrasenias;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.identidad.seguridad.LimitadorDeIntentos;
import com.gimnasio.plataforma.ContextoGimnasio;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Inicio de sesión, consulta de la sesión y token CSRF. El cierre de sesión ({@code POST
 * /api/sesion/salir}) lo atiende Spring Security directamente.
 */
@RestController
class SesionController {

    /** Misma respuesta para correo inexistente, clave incorrecta o cuenta suspendida: no damos pistas. */
    static final Map<String, Object> CREDENCIALES_INVALIDAS =
            Map.of("type", "about:blank", "title", "Unauthorized", "status", 401);

    /** Correo o IP bloqueados por demasiados fallos. Mismo cuerpo exista o no el correo. */
    private static final Map<String, Object> DEMASIADOS_INTENTOS =
            Map.of("type", "about:blank", "title", "Too Many Requests", "status", 429);

    private final AuthenticationManager autenticacion;
    private final FinalizadorDeIngreso finalizador;
    private final ServicioUsuarios usuarios;
    private final LimitadorDeIntentos limitador;

    SesionController(AuthenticationManager autenticacion, FinalizadorDeIngreso finalizador, ServicioUsuarios usuarios,
            LimitadorDeIntentos limitador) {
        this.autenticacion = autenticacion;
        this.finalizador = finalizador;
        this.usuarios = usuarios;
        this.limitador = limitador;
    }

    record Credenciales(String email, String clave) {

        /** Evita que la clave aparezca en un log si alguien imprime el objeto. */
        @Override
        public String toString() {
            return "Credenciales[email=" + email + ", clave=***]";
        }
    }

    /** {@code GET /api/sesion/csrf}: genera la cookie del token CSRF (la app Angular lo llama al arrancar). */
    @GetMapping("/api/sesion/csrf")
    ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken(); // pedir el valor fuerza a generarlo y escribir la cookie
        return ResponseEntity.noContent().build();
    }

    /**
     * {@code POST /api/sesion/ingresar}: {"email": "...", "clave": "..."} → 204 + cookie de sesión.
     *
     * <p>Respuestas: 204 si ingresó; 401 si el correo o la clave no son válidos (sin decir cuál); 429 con
     * {@code Retry-After} si hay demasiados fallos; 400 si faltan datos. Sin MFA (ADR-0008).</p>
     */
    @PostMapping("/api/sesion/ingresar")
    ResponseEntity<?> ingresar(@RequestBody Credenciales credenciales, HttpServletRequest request,
            HttpServletResponse response) {
        if (credenciales == null || credenciales.email() == null || credenciales.email().isBlank()
                || credenciales.clave() == null || credenciales.clave().length() > Contrasenias.LARGO_MAXIMO) {
            return ResponseEntity.badRequest().build();
        }
        String email = ServicioUsuarios.normalizarEmail(credenciales.email());
        String ip = request.getRemoteAddr();

        // Bloqueado: se responde SIN comparar la clave. Así, mientras dura el bloqueo, probar claves no
        // sirve de nada (ni siquiera la correcta entra) y no se gasta CPU en Argon2id.
        Optional<Duration> bloqueo = limitador.bloqueoVigente(email, ip);
        if (bloqueo.isPresent()) {
            return demasiadosIntentos(bloqueo.get());
        }

        Authentication autenticado;
        try {
            autenticado = autenticacion.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email,
                    credenciales.clave()));
        } catch (AuthenticationException e) {
            limitador.registrarFallo(email, ip);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(CREDENCIALES_INVALIDAS);
        }
        limitador.registrarExito(email);
        finalizador.finalizar(autenticado, request, response);
        return ResponseEntity.noContent().build();
    }

    /** 429 + Retry-After en segundos (redondeado hacia arriba: nunca decir "ya podés" antes de tiempo). */
    static ResponseEntity<Map<String, Object>> demasiadosIntentos(Duration falta) {
        long segundos = Math.max(1, (falta.toMillis() + 999) / 1000);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(segundos))
                .body(DEMASIADOS_INTENTOS);
    }

    /**
     * {@code GET /api/sesion/yo}: quién está conectado (requiere sesión) y sus roles.
     *
     * <p>Los roles le sirven a Angular para mostrar u ocultar menús. <b>No son seguridad:</b> quien los
     * cambie en el navegador ve un botón de más, pero el backend le responde 403 igual (SEG-02).</p>
     *
     * <p>Sin sesión responde 401: es la forma estricta de preguntar, la que usan los tests para comprobar que
     * una sesión ya no sirve. Angular, al arrancar, usa {@link #actual} en su lugar.</p>
     */
    @GetMapping("/api/sesion/yo")
    Map<String, Object> yo(Authentication autenticado) {
        return datosDe(autenticado);
    }

    /**
     * {@code GET /api/sesion/actual}: lo mismo que {@code /yo}, pero <b>público</b>. Con sesión responde 200 con
     * el usuario; sin sesión, 204 sin cuerpo (BUG-012).
     *
     * <p><b>Por qué existe:</b> al abrir la página, Angular pregunta "¿hay alguien conectado?". Para un visitante
     * la respuesta "no hay nadie" es normal, no un error. Con {@code /yo} el navegador recibía un 401 y lo pintaba
     * en rojo en la consola de cada visitante: ruido que tapa los errores de verdad.</p>
     *
     * <p><b>Por qué es seguro:</b> no devuelve nada que la sesión no pueda ver con {@code /yo}. Una cookie de otro
     * gimnasio no existe en la base de este (cada sesión vive en la base de su gimnasio), así que acá cuenta como
     * "sin sesión": 204, sin datos ajenos.</p>
     */
    @GetMapping("/api/sesion/actual")
    ResponseEntity<Map<String, Object>> actual(Authentication autenticado) {
        if (autenticado == null || !autenticado.isAuthenticated()
                || autenticado instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(datosDe(autenticado));
    }

    private Map<String, Object> datosDe(Authentication autenticado) {
        List<String> roles = autenticado.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring("ROLE_".length())).sorted().toList();
        // El superadmin que entró con "Entrar a Gym X" no tiene cuenta en el gimnasio (ADR-0003 §2).
        String nombre = autenticado.getName();
        String prefijo = nombre.startsWith(SoporteController.PREFIJO) ? SoporteController.PREFIJO
                : nombre.startsWith(SoporteController.PREFIJO_DISENADOR) ? SoporteController.PREFIJO_DISENADOR : null;
        boolean soporte = prefijo != null;
        return Map.of(
                "email", soporte ? nombre.substring(prefijo.length()) : nombre,
                "nombre", !soporte ? usuarios.nombreDe(nombre).orElse("")
                        : prefijo.equals(SoporteController.PREFIJO) ? "Superadmin" : "Diseñador/a de la plataforma",
                "gimnasio", ContextoGimnasio.actual().slug(),
                "roles", roles,
                "soporte", soporte);
    }
}
