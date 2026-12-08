package com.gimnasio.comercial.web;

import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.comercial.DatosPlan;
import com.gimnasio.comercial.DatosPrecio;
import com.gimnasio.comercial.Planes;
import com.gimnasio.comercial.Resultado;
import com.gimnasio.identidad.ServicioUsuarios;

/**
 * Planes y precios (COM-01, COM-02, UC-10, UC-11, ADR-0018).
 *
 * <ul>
 *   <li>{@code GET /api/planes} y {@code GET /api/planes/{id}} → ADMINISTRADOR y RECEPCION (la recepción los
 *       necesita para asignar un plan a un alumno).</li>
 *   <li>Todo lo que cambia algo → solo ADMINISTRADOR. Las reglas están en SeguridadConfig.</li>
 * </ul>
 *
 * <p>Los ids son de la base del gimnasio del dominio: un id de otro gimnasio simplemente no existe acá (404).</p>
 */
@RestController
class PlanesController {

    private final Planes planes;
    private final ServicioUsuarios usuarios;

    PlanesController(Planes planes, ServicioUsuarios usuarios) {
        this.planes = planes;
        this.usuarios = usuarios;
    }

    @GetMapping("/api/planes")
    List<Planes.Resumen> listar(@RequestParam(defaultValue = "false") boolean incluirInactivos) {
        return planes.listar(incluirInactivos);
    }

    @GetMapping("/api/planes/{id}")
    ResponseEntity<Planes.Detalle> ver(@PathVariable long id) {
        return ResponseEntity.of(planes.detalle(id));
    }

    @PostMapping("/api/planes")
    ResponseEntity<?> crear(@RequestBody(required = false) DatosPlan datos, Principal quien) {
        if (datos == null) {
            return errores(List.of("faltan los datos"));
        }
        List<String> errores = datos.errores();
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        return responder(planes.crear(datos, actor(quien)), true);
    }

    @PutMapping("/api/planes/{id}")
    ResponseEntity<?> editar(@PathVariable long id, @RequestBody(required = false) DatosPlan.Textos textos, Principal quien) {
        if (textos == null) {
            return errores(List.of("faltan los datos"));
        }
        List<String> errores = textos.errores();
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        return responder(planes.editarTextos(id, textos, actor(quien)), false);
    }

    record Activo(Boolean activo) {
    }

    @PutMapping("/api/planes/{id}/activo")
    ResponseEntity<?> activo(@PathVariable long id, @RequestBody(required = false) Activo pedido, Principal quien) {
        if (pedido == null || pedido.activo() == null) {
            return errores(List.of("activo: obligatorio"));
        }
        return responder(planes.cambiarActivo(id, pedido.activo(), actor(quien)), false);
    }

    @PostMapping("/api/planes/{id}/precios")
    ResponseEntity<?> agregarPrecio(@PathVariable long id, @RequestBody(required = false) DatosPrecio datos, Principal quien) {
        if (datos == null) {
            return errores(List.of("faltan los datos"));
        }
        List<String> errores = datos.errores();
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        return responder(planes.agregarPrecio(id, datos, actor(quien)), true);
    }

    @DeleteMapping("/api/planes/{id}/precios/{precioId}")
    ResponseEntity<?> cancelarPrecio(@PathVariable long id, @PathVariable long precioId, Principal quien) {
        return responder(planes.cancelarPrecio(id, precioId, actor(quien)), false);
    }

    /** OK → 201 con el id (si se creó algo) o 204 · NO_EXISTE → 404 · INVALIDO → 400 · CONFLICTO → 409. */
    private static ResponseEntity<?> responder(Resultado resultado, boolean crea) {
        return switch (resultado.estado()) {
            case OK -> crea
                    ? ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", resultado.id()))
                    : ResponseEntity.noContent().build();
            case NO_EXISTE -> ResponseEntity.notFound().build();
            case INVALIDO -> errores(List.of(resultado.error()));
            case CONFLICTO -> ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("errores", List.of(resultado.error())));
        };
    }

    private static ResponseEntity<?> errores(List<String> errores) {
        return ResponseEntity.badRequest().body(Map.of("errores", errores));
    }

    private String actor(Principal quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }
}
