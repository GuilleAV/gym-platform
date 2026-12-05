package com.gimnasio.entrenamiento.web;

import java.net.URI;
import java.security.Principal;
import java.util.ArrayList;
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

import com.gimnasio.entrenamiento.ContenidoRutina;
import com.gimnasio.entrenamiento.Entrenamientos;
import com.gimnasio.entrenamiento.Rutinas;
import com.gimnasio.inscripcion.DirectorioAlumnos;

/**
 * Rutinas de los alumnos (ADR-0012 §3). Solo PROFESOR y ADMINISTRADOR (regla en SeguridadConfig).
 *
 * <ul>
 *   <li>{@code GET /api/rutinas/alumnos?q=} → buscar alumno</li>
 *   <li>{@code GET /api/rutinas?alumnoId=} → sus rutinas</li>
 *   <li>{@code POST /api/rutinas} → 201 / 400 / 404 alumno</li>
 *   <li>{@code GET /api/rutinas/{id}} → la rutina con su versión publicada, su borrador y el historial</li>
 *   <li>{@code PUT /api/rutinas/{id}} → nombre y objetivo</li>
 *   <li>{@code PUT /api/rutinas/{id}/borrador} → 204 / 400 (errores con su ruta) / 404 / 409 archivada</li>
 *   <li>{@code DELETE /api/rutinas/{id}/borrador} → 204 / 404</li>
 *   <li>{@code POST /api/rutinas/{id}/publicar} → 204 / 404 / 409 sin borrador o archivada</li>
 *   <li>{@code PUT /api/rutinas/{id}/activa} → archivar o reactivar</li>
 *   <li>{@code GET /api/rutinas/progreso?alumnoId=} y {@code /progreso/{ejercicioId}?alumnoId=} → progreso del alumno</li>
 * </ul>
 */
@RestController
class RutinasController {

    private final Rutinas rutinas;
    private final DirectorioAlumnos alumnos;
    private final Entrenamientos entrenamientos;

    RutinasController(Rutinas rutinas, DirectorioAlumnos alumnos, Entrenamientos entrenamientos) {
        this.rutinas = rutinas;
        this.alumnos = alumnos;
        this.entrenamientos = entrenamientos;
    }

    @GetMapping("/api/rutinas/alumnos")
    List<DirectorioAlumnos.Alumno> buscarAlumnos(@RequestParam(required = false) String q) {
        return alumnos.buscar(q);
    }

    /** El progreso de un alumno, para que el profesor lo vea (ADR-0012 §6). */
    @GetMapping("/api/rutinas/progreso")
    List<Entrenamientos.EjercicioHecho> ejerciciosDe(@RequestParam long alumnoId) {
        return entrenamientos.ejerciciosHechos(alumnoId);
    }

    @GetMapping("/api/rutinas/progreso/{ejercicioId}")
    List<Entrenamientos.PuntoDeProgreso> progresoDe(@PathVariable long ejercicioId, @RequestParam long alumnoId) {
        return entrenamientos.progreso(alumnoId, ejercicioId);
    }

    @GetMapping("/api/rutinas")
    List<Rutinas.Resumen> deAlumno(@RequestParam long alumnoId) {
        return rutinas.deAlumno(alumnoId);
    }

    record DatosRutina(Long alumnoId, String nombre, String objetivo) {
        List<String> errores(boolean nueva) {
            List<String> errores = new ArrayList<>();
            if (nueva && alumnoId == null) {
                errores.add("alumnoId: obligatorio");
            }
            if (nombre == null || nombre.isBlank() || nombre.strip().length() > 80) {
                errores.add("nombre: obligatorio, hasta 80 caracteres");
            }
            if (objetivo != null && objetivo.strip().length() > 200) {
                errores.add("objetivo: hasta 200 caracteres");
            }
            return errores;
        }

        String objetivoLimpio() {
            return objetivo == null || objetivo.isBlank() ? null : objetivo.strip();
        }
    }

    @PostMapping("/api/rutinas")
    ResponseEntity<?> crear(@RequestBody(required = false) DatosRutina datos, Principal quien) {
        List<String> errores = datos == null ? List.of("faltan los datos") : datos.errores(true);
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        return rutinas.crear(datos.alumnoId(), datos.nombre().strip(), datos.objetivoLimpio(), quien.getName())
                .<ResponseEntity<?>>map(id -> ResponseEntity.created(URI.create("/api/rutinas/" + id)).body(Map.of("id", id)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/rutinas/{id}")
    ResponseEntity<Rutinas.Detalle> ver(@PathVariable long id) {
        return ResponseEntity.of(rutinas.ver(id));
    }

    @PutMapping("/api/rutinas/{id}")
    ResponseEntity<?> cambiarDatos(@PathVariable long id, @RequestBody(required = false) DatosRutina datos) {
        List<String> errores = datos == null ? List.of("faltan los datos") : datos.errores(false);
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        return rutinas.cambiarDatos(id, datos.nombre().strip(), datos.objetivoLimpio())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PutMapping("/api/rutinas/{id}/borrador")
    ResponseEntity<?> guardarBorrador(@PathVariable long id, @RequestBody(required = false) ContenidoRutina contenido,
            Principal quien) {
        if (contenido == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("faltan los datos")));
        }
        return respuesta(rutinas.guardarBorrador(id, contenido, quien.getName()));
    }

    @DeleteMapping("/api/rutinas/{id}/borrador")
    ResponseEntity<?> descartarBorrador(@PathVariable long id) {
        return rutinas.descartarBorrador(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/api/rutinas/{id}/publicar")
    ResponseEntity<?> publicar(@PathVariable long id, Principal quien) {
        return respuesta(rutinas.publicar(id, quien.getName()));
    }

    record Activa(boolean activa) {
    }

    @PutMapping("/api/rutinas/{id}/activa")
    ResponseEntity<?> activa(@PathVariable long id, @RequestBody(required = false) Activa pedido, Principal quien) {
        if (pedido == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("activa: obligatorio")));
        }
        return rutinas.cambiarEstado(id, pedido.activa(), quien.getName())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private static ResponseEntity<?> respuesta(Rutinas.Resultado resultado) {
        return switch (resultado) {
            case Rutinas.Resultado.Hecho() -> ResponseEntity.noContent().build();
            case Rutinas.Resultado.NoEncontrada() -> ResponseEntity.notFound().build();
            case Rutinas.Resultado.Archivada() -> conflicto("La rutina está archivada: reactivala para cambiarla");
            case Rutinas.Resultado.SinCambios() -> conflicto("No hay cambios para publicar");
            case Rutinas.Resultado.Invalido(var errores) -> ResponseEntity.badRequest().body(Map.of("errores", errores));
        };
    }

    private static ResponseEntity<?> conflicto(String mensaje) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", mensaje));
    }
}
