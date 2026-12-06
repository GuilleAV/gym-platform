package com.gimnasio.inscripcion.web;

import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.inscripcion.PostulacionesProfesor;
import com.gimnasio.inscripcion.SolicitudesWeb;
import com.gimnasio.inscripcion.antirrobots.Altcha;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Postulación de profesores desde la página del gimnasio (UC-03, ADR-0013).
 *
 * <p>Públicos (el desafío antirrobots es el mismo de la inscripción: {@code GET /api/inscripcion/desafio}):</p>
 * <ul>
 *   <li>{@code POST /api/postulacion} → 202 SIEMPRE que los datos y el desafío estén bien / 400 / 429</li>
 *   <li>{@code POST /api/postulacion/confirmar} → 204 / 404</li>
 * </ul>
 * <p>Del administrador (por estar bajo /api/profesores/**):</p>
 * <ul>
 *   <li>{@code GET /api/profesores/postulaciones} → la bandeja</li>
 *   <li>{@code POST /api/profesores/postulaciones/{id}/aprobar} → 201 / 404 / 409 (el correo ya tiene cuenta o el rol
 *       PROFESOR está desactivado)</li>
 *   <li>{@code POST /api/profesores/postulaciones/{id}/rechazar} → 204 / 404</li>
 * </ul>
 */
@RestController
class PostulacionController {

    private final PostulacionesProfesor postulaciones;
    private final SolicitudesWeb solicitudes;
    private final Altcha altcha;

    PostulacionController(PostulacionesProfesor postulaciones, SolicitudesWeb solicitudes, Altcha altcha) {
        this.postulaciones = postulaciones;
        this.solicitudes = solicitudes;
        this.altcha = altcha;
    }

    /** @param sitioWeb campo trampa (ver InscripcionPublicaController) */
    record Pedido(String nombre, String apellido, String email, String celular, String formacion, String especialidades,
            String presentacion, String sitioWeb, String altcha) {
    }

    @PostMapping("/api/postulacion")
    ResponseEntity<?> postular(@RequestBody(required = false) Pedido pedido, HttpServletRequest request) {
        if (pedido == null) {
            return errores(List.of("faltan los datos"));
        }
        PostulacionesProfesor.Formulario formulario = new PostulacionesProfesor.Formulario(pedido.nombre(), pedido.apellido(),
                pedido.email(), pedido.celular(), pedido.formacion(), pedido.especialidades(), pedido.presentacion());
        List<String> errores = formulario.errores();
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        if (pedido.sitioWeb() != null && !pedido.sitioWeb().isBlank()) {
            return ResponseEntity.accepted().build();
        }
        if (!altcha.verificar(pedido.altcha())) {
            return errores(List.of("altcha: la verificación antirrobots no es válida o venció; probá de nuevo"));
        }
        // El mismo límite por IP que la inscripción de alumnos: suma los dos formularios.
        if (solicitudes.superaElLimite(request.getRemoteAddr())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "3600")
                    .body(Map.of("error", "Demasiados pedidos desde esta conexión. Probá más tarde."));
        }
        postulaciones.recibir(formulario, Urls.base(request));
        return ResponseEntity.accepted().build();
    }

    record Confirmacion(String token) {
    }

    @PostMapping("/api/postulacion/confirmar")
    ResponseEntity<?> confirmar(@RequestBody(required = false) Confirmacion confirmacion) {
        return confirmacion != null && postulaciones.confirmar(confirmacion.token())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/api/profesores/postulaciones")
    List<PostulacionesProfesor.Pendiente> bandeja() {
        return postulaciones.pendientes();
    }

    @PostMapping("/api/profesores/postulaciones/{id}/aprobar")
    ResponseEntity<?> aprobar(@PathVariable long id, Principal quien, HttpServletRequest request) {
        return switch (postulaciones.aprobar(id, quien.getName(), Urls.base(request))) {
            case PostulacionesProfesor.Aprobacion.Aprobada(var usuarioId) ->
                ResponseEntity.status(HttpStatus.CREATED).body(Map.of("usuarioId", usuarioId));
            case PostulacionesProfesor.Aprobacion.NoEncontrada() -> ResponseEntity.notFound().build();
            case PostulacionesProfesor.Aprobacion.CuentaExistente() -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Ese correo ya tiene una cuenta en el gimnasio. Asignale el rol desde Personal o rechazá la postulación."));
            case PostulacionesProfesor.Aprobacion.RolInactivo() -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "El rol Profesor está desactivado en este gimnasio."));
        };
    }

    record Rechazo(String motivo) {
    }

    @PostMapping("/api/profesores/postulaciones/{id}/rechazar")
    ResponseEntity<?> rechazar(@PathVariable long id, @RequestBody(required = false) Rechazo rechazo, Principal quien) {
        return postulaciones.rechazar(id, rechazo == null ? null : rechazo.motivo(), quien.getName())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private static ResponseEntity<?> errores(List<String> errores) {
        return ResponseEntity.badRequest().body(Map.of("errores", errores));
    }
}
