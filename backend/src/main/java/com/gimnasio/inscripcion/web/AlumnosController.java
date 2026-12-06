package com.gimnasio.inscripcion.web;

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

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.GestionAlumnos;
import com.gimnasio.inscripcion.RevisionDeFichas;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Gestión de alumnos y revisión final de fichas (ALU-01, INS-02/03, ADR-0014). ADMINISTRADOR y RECEPCION (reglas en
 * SeguridadConfig).
 *
 * <ul>
 *   <li>{@code GET /api/alumnos?q=&estado=&pagina=} → página de 25</li>
 *   <li>{@code GET|PUT /api/alumnos/{id}} → ver / editar (204, 400, 404)</li>
 *   <li>{@code POST /api/alumnos/{id}/baja} {@code {motivo}} · {@code POST /api/alumnos/{id}/reactivar} → 204 / 404 / 409</li>
 *   <li>{@code POST /api/inscripciones/{id}/revision/aprobar|corregir|rechazar} → 204 / 400 / 404 (ya no está en revisión)</li>
 * </ul>
 */
@RestController
class AlumnosController {

    private final GestionAlumnos alumnos;
    private final RevisionDeFichas revision;
    private final ServicioUsuarios usuarios;

    AlumnosController(GestionAlumnos alumnos, RevisionDeFichas revision, ServicioUsuarios usuarios) {
        this.alumnos = alumnos;
        this.revision = revision;
        this.usuarios = usuarios;
    }

    @GetMapping("/api/alumnos")
    ResponseEntity<?> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String estado,
            @RequestParam(defaultValue = "0") int pagina) {
        if (estado != null && !GestionAlumnos.ESTADOS.contains(estado)) {
            return errores(List.of("estado: desconocido"));
        }
        if (q != null && q.length() > 100) {
            return errores(List.of("q: hasta 100 caracteres"));
        }
        return ResponseEntity.ok(alumnos.listar(q, estado, Math.min(Math.max(pagina, 0), 10_000)));
    }

    @GetMapping("/api/alumnos/{id}")
    ResponseEntity<GestionAlumnos.Detalle> ver(@PathVariable long id) {
        return ResponseEntity.of(alumnos.ver(id));
    }

    @PutMapping("/api/alumnos/{id}")
    ResponseEntity<?> editar(@PathVariable long id, @RequestBody(required = false) GestionAlumnos.Edicion edicion,
            Principal quien) {
        if (edicion == null) {
            return errores(List.of("faltan los datos"));
        }
        List<String> errores = alumnos.erroresDe(edicion);
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        return respuesta(alumnos.editar(id, edicion, actor(quien)), "");
    }

    record Motivo(String motivo) {
    }

    @PostMapping("/api/alumnos/{id}/baja")
    ResponseEntity<?> baja(@PathVariable long id, @RequestBody(required = false) Motivo pedido, Principal quien) {
        return respuesta(alumnos.darDeBaja(id, pedido == null ? null : pedido.motivo(), actor(quien)),
                "Solo se puede dar de baja a un alumno activo");
    }

    @PostMapping("/api/alumnos/{id}/reactivar")
    ResponseEntity<?> reactivar(@PathVariable long id, Principal quien) {
        return respuesta(alumnos.reactivar(id, actor(quien)), "El alumno no está dado de baja");
    }

    // ------------------------------------------------------------ revisión final (modo COMPLETO)

    @PostMapping("/api/inscripciones/{id}/revision/aprobar")
    ResponseEntity<?> aprobar(@PathVariable long id, Principal quien) {
        return resultado(revision.aprobar(id, quien.getName()));
    }

    @PostMapping("/api/inscripciones/{id}/revision/corregir")
    ResponseEntity<?> corregir(@PathVariable long id, @RequestBody(required = false) Motivo pedido, Principal quien,
            HttpServletRequest request) {
        if (pedido == null || pedido.motivo() == null || pedido.motivo().isBlank() || pedido.motivo().strip().length() > 500) {
            return errores(List.of("motivo: obligatorio (qué tiene que corregir), hasta 500 caracteres"));
        }
        return resultado(revision.pedirCorreccion(id, pedido.motivo(), quien.getName(), Urls.base(request)));
    }

    @PostMapping("/api/inscripciones/{id}/revision/rechazar")
    ResponseEntity<?> rechazar(@PathVariable long id, @RequestBody(required = false) Motivo pedido, Principal quien) {
        return resultado(revision.rechazar(id, pedido == null ? null : pedido.motivo(), quien.getName()));
    }

    private static ResponseEntity<?> resultado(RevisionDeFichas.Resultado r) {
        return r == RevisionDeFichas.Resultado.HECHO ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private static ResponseEntity<?> respuesta(GestionAlumnos.Cambio cambio, String conflicto) {
        return switch (cambio) {
            case HECHO -> ResponseEntity.noContent().build();
            case NO_ENCONTRADO -> ResponseEntity.notFound().build();
            case NO_CORRESPONDE -> ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", conflicto));
        };
    }

    private static ResponseEntity<?> errores(List<String> errores) {
        return ResponseEntity.badRequest().body(Map.of("errores", errores));
    }

    private String actor(Principal quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }
}
