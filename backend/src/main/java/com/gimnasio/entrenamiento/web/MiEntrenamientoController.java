package com.gimnasio.entrenamiento.web;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.entrenamiento.Entrenamientos;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.DirectorioAlumnos;

/**
 * El alumno entrena (ADR-0012 §4, RUT-03). Solo rol ALUMNO (regla en SeguridadConfig).
 *
 * <p>Ninguna ruta recibe un id de alumno: se saca del usuario de la sesión. Una sesión de entrenamiento de otro alumno
 * responde 404, igual que una que no existe (no se revela que existe).
 *
 * <ul>
 *   <li>{@code GET  /api/mi-entrenamiento} → mis rutinas publicadas y la sesión abierta de hoy</li>
 *   <li>{@code POST /api/mi-entrenamiento/sesiones} {@code {diaId}} → 201 con el id / 404</li>
 *   <li>{@code GET  /api/mi-entrenamiento/sesiones/{id}} → lo indicado, lo registrado y la vez pasada</li>
 *   <li>{@code PUT  /api/mi-entrenamiento/sesiones/{id}/series} → 200 {@code {version}} / 400 / 404 / 409 (otro dispositivo)</li>
 *   <li>{@code POST /api/mi-entrenamiento/sesiones/{id}/terminar} {@code {version}} → 200 / 404 / 409</li>
 *   <li>{@code GET  /api/mi-entrenamiento/progreso} y {@code /progreso/{ejercicioId}}</li>
 * </ul>
 */
@RestController
class MiEntrenamientoController {

    private final Entrenamientos entrenamientos;
    private final DirectorioAlumnos alumnos;
    private final ServicioUsuarios usuarios;

    MiEntrenamientoController(Entrenamientos entrenamientos, DirectorioAlumnos alumnos, ServicioUsuarios usuarios) {
        this.entrenamientos = entrenamientos;
        this.alumnos = alumnos;
        this.usuarios = usuarios;
    }

    @GetMapping("/api/mi-entrenamiento")
    ResponseEntity<?> hoy(Principal quien) {
        return comoAlumno(quien, id -> ResponseEntity.ok(entrenamientos.hoy(id)));
    }

    record Empezar(Long diaId) {
    }

    @PostMapping("/api/mi-entrenamiento/sesiones")
    ResponseEntity<?> empezar(@RequestBody(required = false) Empezar pedido, Principal quien) {
        if (pedido == null || pedido.diaId() == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("diaId: obligatorio")));
        }
        return comoAlumno(quien, alumno -> entrenamientos.empezar(alumno, pedido.diaId(), "APP")
                .<ResponseEntity<?>>map(id -> ResponseEntity.created(URI.create("/api/mi-entrenamiento/sesiones/" + id))
                        .body(Map.of("id", id)))
                .orElseGet(() -> ResponseEntity.notFound().build()));
    }

    @GetMapping("/api/mi-entrenamiento/sesiones/{id}")
    ResponseEntity<?> ver(@PathVariable long id, Principal quien) {
        return comoAlumno(quien, alumno -> ResponseEntity.of(entrenamientos.ver(alumno, id)));
    }

    @PutMapping("/api/mi-entrenamiento/sesiones/{id}/series")
    ResponseEntity<?> registrar(@PathVariable long id, @RequestBody(required = false) Entrenamientos.DatosSerie datos,
            Principal quien) {
        if (datos == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("faltan los datos")));
        }
        return comoAlumno(quien, alumno -> respuesta(entrenamientos.registrar(alumno, id, datos)));
    }

    record Terminar(Integer version) {
    }

    @PostMapping("/api/mi-entrenamiento/sesiones/{id}/terminar")
    ResponseEntity<?> terminar(@PathVariable long id, @RequestBody(required = false) Terminar pedido, Principal quien) {
        return comoAlumno(quien, alumno -> respuesta(entrenamientos.terminar(alumno, id, pedido == null ? null : pedido.version())));
    }

    @GetMapping("/api/mi-entrenamiento/progreso")
    ResponseEntity<?> ejercicios(Principal quien) {
        return comoAlumno(quien, alumno -> ResponseEntity.ok(entrenamientos.ejerciciosHechos(alumno)));
    }

    @GetMapping("/api/mi-entrenamiento/progreso/{ejercicioId}")
    ResponseEntity<?> progreso(@PathVariable long ejercicioId, Principal quien) {
        return comoAlumno(quien, alumno -> ResponseEntity.ok(entrenamientos.progreso(alumno, ejercicioId)));
    }

    /** Resuelve el alumno de la cuenta. Una cuenta con rol ALUMNO pero sin ficha vinculada no tiene nada que ver. */
    private ResponseEntity<?> comoAlumno(Principal quien, Function<Long, ResponseEntity<?>> accion) {
        Optional<Long> alumno = usuarios.idDe(quien.getName()).flatMap(alumnos::idPorUsuario);
        return alumno.<ResponseEntity<?>>map(accion)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Tu cuenta no tiene ficha de alumno")));
    }

    static ResponseEntity<?> respuesta(Entrenamientos.Resultado resultado) {
        return switch (resultado) {
            case Entrenamientos.Resultado.Hecho(var version) -> ResponseEntity.ok(Map.of("version", version));
            case Entrenamientos.Resultado.NoEncontrada() -> ResponseEntity.notFound().build();
            case Entrenamientos.Resultado.Conflicto(var actual) -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "La sesión se actualizó desde otro dispositivo. Recargá.", "version", actual));
            case Entrenamientos.Resultado.Invalido(var errores) -> ResponseEntity.badRequest().body(Map.of("errores", errores));
        };
    }
}
