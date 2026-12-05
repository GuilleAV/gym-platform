package com.gimnasio.profesores.web;

import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.profesores.DatosProfesor;
import com.gimnasio.profesores.FichasDeProfesor;

/**
 * Fichas de profesores (PRO-01, ADR-0013).
 *
 * <ul>
 *   <li>{@code GET /api/profesores} · {@code GET|PUT /api/profesores/{usuarioId}} ·
 *       {@code PUT /api/profesores/{usuarioId}/visible} → solo ADMINISTRADOR (regla en SeguridadConfig)</li>
 *   <li>{@code GET|PUT /api/mi-perfil-profesor} → el profesor, su propia ficha (sale de la sesión, nunca de la URL)</li>
 * </ul>
 */
@RestController
class ProfesoresController {

    private final FichasDeProfesor fichas;
    private final ServicioUsuarios usuarios;

    ProfesoresController(FichasDeProfesor fichas, ServicioUsuarios usuarios) {
        this.fichas = fichas;
        this.usuarios = usuarios;
    }

    @GetMapping("/api/profesores")
    List<FichasDeProfesor.Ficha> listar() {
        return fichas.listar();
    }

    @GetMapping("/api/profesores/{usuarioId}")
    ResponseEntity<FichasDeProfesor.Ficha> ver(@PathVariable long usuarioId) {
        return ResponseEntity.of(fichas.de(usuarioId));
    }

    @PutMapping("/api/profesores/{usuarioId}")
    ResponseEntity<?> guardar(@PathVariable long usuarioId, @RequestBody(required = false) DatosProfesor datos, Principal quien) {
        return guardarFicha(usuarioId, datos, quien);
    }

    record Visible(Boolean visible) {
    }

    @PutMapping("/api/profesores/{usuarioId}/visible")
    ResponseEntity<?> visible(@PathVariable long usuarioId, @RequestBody(required = false) Visible pedido, Principal quien) {
        if (pedido == null || pedido.visible() == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("visible: obligatorio")));
        }
        return fichas.cambiarVisible(usuarioId, pedido.visible(), actor(quien))
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/api/mi-perfil-profesor")
    ResponseEntity<FichasDeProfesor.Ficha> miFicha(Principal quien) {
        return ResponseEntity.of(usuarios.idDe(quien.getName()).flatMap(fichas::de));
    }

    @PutMapping("/api/mi-perfil-profesor")
    ResponseEntity<?> guardarMiFicha(@RequestBody(required = false) DatosProfesor datos, Principal quien) {
        return usuarios.idDe(quien.getName()).<ResponseEntity<?>>map(id -> guardarFicha(id, datos, quien))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private ResponseEntity<?> guardarFicha(long usuarioId, DatosProfesor datos, Principal quien) {
        if (datos == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("faltan los datos")));
        }
        List<String> errores = datos.errores();
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        return fichas.guardar(usuarioId, datos, actor(quien))
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private String actor(Principal quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }
}
