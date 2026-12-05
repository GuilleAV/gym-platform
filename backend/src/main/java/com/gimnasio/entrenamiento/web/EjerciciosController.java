package com.gimnasio.entrenamiento.web;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.entrenamiento.CatalogoEjercicios;
import com.gimnasio.entrenamiento.DatosEjercicio;

/**
 * El catálogo de ejercicios (ADR-0012). Solo PROFESOR y ADMINISTRADOR (regla en SeguridadConfig).
 *
 * <ul>
 *   <li>{@code GET /api/ejercicios?q=&grupo=&ocultos=true} → lista</li>
 *   <li>{@code GET /api/ejercicios/musculos} → los músculos, para los filtros y el formulario</li>
 *   <li>{@code POST /api/ejercicios} → 201 / 400 / 409 nombre repetido</li>
 *   <li>{@code PUT /api/ejercicios/{id}} → 204 / 400 / 404 / 409 (de fábrica o nombre repetido)</li>
 *   <li>{@code PUT /api/ejercicios/{id}/visible} → 204 / 404</li>
 * </ul>
 */
@RestController
class EjerciciosController {

    private final CatalogoEjercicios catalogo;

    EjerciciosController(CatalogoEjercicios catalogo) {
        this.catalogo = catalogo;
    }

    @GetMapping("/api/ejercicios")
    List<CatalogoEjercicios.Ejercicio> buscar(@RequestParam(required = false) String q,
            @RequestParam(required = false) String grupo, @RequestParam(defaultValue = "false") boolean ocultos) {
        return catalogo.buscar(q, grupo, ocultos);
    }

    @GetMapping("/api/ejercicios/musculos")
    List<CatalogoEjercicios.Musculo> musculos() {
        return catalogo.musculos();
    }

    @PostMapping("/api/ejercicios")
    ResponseEntity<?> crear(@RequestBody(required = false) DatosEjercicio datos, Principal quien) {
        List<String> errores = errores(datos);
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        return catalogo.crear(datos, quien.getName())
                .<ResponseEntity<?>>map(id -> ResponseEntity.created(URI.create("/api/ejercicios/" + id)).body(Map.of("id", id)))
                .orElseGet(() -> conflicto("Ya hay un ejercicio con ese nombre"));
    }

    @PutMapping("/api/ejercicios/{id}")
    ResponseEntity<?> editar(@PathVariable long id, @RequestBody(required = false) DatosEjercicio datos, Principal quien) {
        List<String> errores = errores(datos);
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        return switch (catalogo.editar(id, datos, quien.getName())) {
            case HECHO -> ResponseEntity.noContent().build();
            case NO_ENCONTRADO -> ResponseEntity.notFound().build();
            case DE_FABRICA -> conflicto("Los ejercicios de fábrica no se editan: podés ocultarlo y crear uno propio");
            case NOMBRE_REPETIDO -> conflicto("Ya hay un ejercicio con ese nombre");
        };
    }

    record Visible(boolean visible) {
    }

    @PutMapping("/api/ejercicios/{id}/visible")
    ResponseEntity<?> visible(@PathVariable long id, @RequestBody(required = false) Visible pedido, Principal quien) {
        if (pedido == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("visible: obligatorio")));
        }
        return catalogo.cambiarVisible(id, pedido.visible(), quien.getName()) == CatalogoEjercicios.Cambio.HECHO
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    private List<String> errores(DatosEjercicio datos) {
        return datos == null ? List.of("faltan los datos") : datos.errores(catalogo.codigosDeMusculos());
    }

    private static ResponseEntity<?> conflicto(String mensaje) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", mensaje));
    }
}
