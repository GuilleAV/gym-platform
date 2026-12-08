package com.gimnasio.comercial.web;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.comercial.Membresias;
import com.gimnasio.comercial.Resultado;
import com.gimnasio.identidad.ServicioUsuarios;

/**
 * El plan de cada alumno (ADR-0018 paso 2). Va bajo {@code /api/alumnos/**}: ADMINISTRADOR y RECEPCION (la regla está
 * en SeguridadConfig). La recepción es quien asigna el plan al inscribir.
 *
 * <ul>
 *   <li>{@code GET /api/alumnos/{id}/membresias}</li>
 *   <li>{@code POST /api/alumnos/{id}/membresias} {planId, desde?}: asignar</li>
 *   <li>{@code POST /api/alumnos/{id}/membresias/cambio} {planId, desde?}: cambiar el plan mensual</li>
 *   <li>{@code POST /api/alumnos/{id}/membresias/{membresiaId}/terminar} {hasta?, motivo?}</li>
 * </ul>
 */
@RestController
class MembresiasController {

    private final Membresias membresias;
    private final ServicioUsuarios usuarios;

    MembresiasController(Membresias membresias, ServicioUsuarios usuarios) {
        this.membresias = membresias;
        this.usuarios = usuarios;
    }

    record Pedido(Long planId, LocalDate desde) {
    }

    record Fin(LocalDate hasta, String motivo) {
    }

    @GetMapping("/api/alumnos/{id}/membresias")
    ResponseEntity<List<Membresias.Membresia>> listar(@PathVariable long id) {
        return ResponseEntity.of(membresias.deAlumno(id));
    }

    @PostMapping("/api/alumnos/{id}/membresias")
    ResponseEntity<?> asignar(@PathVariable long id, @RequestBody(required = false) Pedido pedido, Principal quien) {
        if (pedido == null || pedido.planId() == null) {
            return errores("planId: obligatorio");
        }
        return responder(membresias.asignar(id, pedido.planId(), pedido.desde(), actor(quien)), true);
    }

    @PostMapping("/api/alumnos/{id}/membresias/cambio")
    ResponseEntity<?> cambiar(@PathVariable long id, @RequestBody(required = false) Pedido pedido, Principal quien) {
        if (pedido == null || pedido.planId() == null) {
            return errores("planId: obligatorio");
        }
        return responder(membresias.cambiarPlan(id, pedido.planId(), pedido.desde(), actor(quien)), true);
    }

    @PostMapping("/api/alumnos/{id}/membresias/{membresiaId}/terminar")
    ResponseEntity<?> terminar(@PathVariable long id, @PathVariable long membresiaId,
            @RequestBody(required = false) Fin fin, Principal quien) {
        Fin f = fin == null ? new Fin(null, null) : fin;
        return responder(membresias.terminar(id, membresiaId, f.hasta(), f.motivo(), actor(quien)), false);
    }

    private static ResponseEntity<?> responder(Resultado resultado, boolean crea) {
        return switch (resultado.estado()) {
            case OK -> crea
                    ? ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", resultado.id()))
                    : ResponseEntity.noContent().build();
            case NO_EXISTE -> ResponseEntity.notFound().build();
            case INVALIDO -> errores(resultado.error());
            case CONFLICTO -> ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("errores", List.of(resultado.error())));
        };
    }

    private static ResponseEntity<?> errores(String error) {
        return ResponseEntity.badRequest().body(Map.of("errores", List.of(error)));
    }

    private String actor(Principal quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }
}
