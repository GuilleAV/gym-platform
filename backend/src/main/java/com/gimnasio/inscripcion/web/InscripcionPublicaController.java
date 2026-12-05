package com.gimnasio.inscripcion.web;

import java.net.URI;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.inscripcion.DatosMostrador;
import com.gimnasio.inscripcion.ServicioInscripcion;
import com.gimnasio.inscripcion.ServicioInscripcion.Aprobacion;
import com.gimnasio.inscripcion.SolicitudesWeb;
import com.gimnasio.inscripcion.antirrobots.Altcha;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Inscripción pública desde la página del gimnasio (ADR-0010).
 *
 * <p>Públicos (sin sesión; las reglas están en SeguridadConfig):</p>
 * <ul>
 *   <li>{@code GET /api/inscripcion/desafio} → el desafío antirrobots (ALTCHA)</li>
 *   <li>{@code POST /api/inscripcion/solicitud} → 202 SIEMPRE que los datos y el desafío estén bien, exista o no el
 *       correo / 400 con los errores / 429 demasiados envíos desde esa IP</li>
 *   <li>{@code POST /api/inscripcion/confirmar} → 204 confirmada / 404 enlace inválido, vencido o usado</li>
 * </ul>
 * <p>De la recepción (ADMINISTRADOR o RECEPCION, por estar bajo /api/inscripciones/**):</p>
 * <ul>
 *   <li>{@code GET /api/inscripciones/solicitudes} → la bandeja</li>
 *   <li>{@code POST /api/inscripciones/solicitudes/{id}/aprobar} → 201 / 404 / 409 correo ya registrado</li>
 *   <li>{@code POST /api/inscripciones/solicitudes/{id}/rechazar} → 204 / 404</li>
 * </ul>
 */
@RestController
class InscripcionPublicaController {

    private final SolicitudesWeb solicitudes;
    private final ServicioInscripcion inscripciones;
    private final Altcha altcha;

    InscripcionPublicaController(SolicitudesWeb solicitudes, ServicioInscripcion inscripciones, Altcha altcha) {
        this.solicitudes = solicitudes;
        this.inscripciones = inscripciones;
        this.altcha = altcha;
    }

    @GetMapping("/api/inscripcion/desafio")
    ResponseEntity<Map<String, Object>> desafio() {
        // no-store: cada visitante recibe uno nuevo; un desafío guardado en una caché lo resolvería uno y usarían todos.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(altcha.desafio());
    }

    /**
     * @param sitioWeb campo trampa: invisible para las personas (la pantalla lo esconde); los robots que completan
     *                 todo lo llenan
     * @param altcha   la solución del desafío, en base64, tal como la arma el widget
     */
    record Formulario(String nombre, String apellido, String email, String celular, LocalDate fechaNacimiento,
            String sitioWeb, String altcha) {
    }

    @PostMapping("/api/inscripcion/solicitud")
    ResponseEntity<?> solicitar(@RequestBody(required = false) Formulario formulario, HttpServletRequest request) {
        if (formulario == null) {
            return errores(List.of("faltan los datos"));
        }
        DatosMostrador datos = new DatosMostrador(formulario.nombre(), formulario.apellido(), formulario.email(),
                formulario.celular(), formulario.fechaNacimiento());
        List<String> errores = solicitudes.errores(datos);
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        if (formulario.sitioWeb() != null && !formulario.sitioWeb().isBlank()) {
            return ResponseEntity.accepted().build(); // un robot: se le responde como a todos y no se hace nada
        }
        // El desafío se verifica DESPUÉS de los datos: si alguien se equivoca en un campo, no pierde el desafío resuelto.
        if (!altcha.verificar(formulario.altcha())) {
            return errores(List.of("altcha: la verificación antirrobots no es válida o venció; probá de nuevo"));
        }
        if (solicitudes.superaElLimite(request.getRemoteAddr())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "3600")
                    .body(Map.of("error", "Demasiados pedidos desde esta conexión. Probá más tarde o acercate a la recepción."));
        }
        solicitudes.recibir(datos, Urls.base(request));
        return ResponseEntity.accepted().build();
    }

    record Confirmacion(String token) {
    }

    @PostMapping("/api/inscripcion/confirmar")
    ResponseEntity<?> confirmar(@RequestBody(required = false) Confirmacion confirmacion) {
        return confirmacion != null && solicitudes.confirmar(confirmacion.token())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    // ------------------------------------------------------------------ bandeja de la recepción

    @GetMapping("/api/inscripciones/solicitudes")
    List<SolicitudesWeb.Pendiente> bandeja() {
        return solicitudes.pendientes();
    }

    @PostMapping("/api/inscripciones/solicitudes/{id}/aprobar")
    ResponseEntity<?> aprobar(@PathVariable long id, Principal quien, HttpServletRequest request) {
        return switch (inscripciones.aprobarSolicitud(id, quien.getName(), Urls.base(request))) {
            case Aprobacion.Aprobada(var inscripcion) ->
                ResponseEntity.created(URI.create("/api/inscripciones/" + inscripcion.id())).body(inscripcion);
            case Aprobacion.NoEncontrada() -> ResponseEntity.notFound().build();
            case Aprobacion.CorreoEnUso() -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Ese correo ya está registrado en este gimnasio: buscalo en la lista o rechazá la solicitud"));
        };
    }

    record Rechazo(String motivo) {
    }

    @PostMapping("/api/inscripciones/solicitudes/{id}/rechazar")
    ResponseEntity<?> rechazar(@PathVariable long id, @RequestBody(required = false) Rechazo rechazo, Principal quien) {
        return solicitudes.rechazar(id, rechazo == null ? null : rechazo.motivo(), quien.getName())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    private static ResponseEntity<?> errores(List<String> errores) {
        return ResponseEntity.badRequest().body(Map.of("errores", errores));
    }
}
