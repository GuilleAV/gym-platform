package com.gimnasio.kiosco.web;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.DirectorioAlumnos;
import com.gimnasio.kiosco.PinesDeKiosco;
import com.gimnasio.kiosco.Terminales;

/**
 * La parte del kiosco que se maneja con sesión (ADR-0016). Las reglas de rol están en SeguridadConfig.
 *
 * <ul>
 *   <li>{@code GET|POST /api/kiosco/terminales} · {@code POST /api/kiosco/terminales/{id}/codigo|revocar} → ADMINISTRADOR</li>
 *   <li>{@code GET|PUT /api/mi-kiosco} → el alumno: su PIN, su alias y si aparece en el tablero</li>
 *   <li>{@code PUT /api/alumnos/{id}/pin-kiosco} → la recepción carga el PIN que elige quien no usa la app</li>
 * </ul>
 */
@RestController
class GestionKioscoController {

    private final Terminales terminales;
    private final PinesDeKiosco pines;
    private final DirectorioAlumnos alumnos;
    private final ServicioUsuarios usuarios;

    GestionKioscoController(Terminales terminales, PinesDeKiosco pines, DirectorioAlumnos alumnos, ServicioUsuarios usuarios) {
        this.terminales = terminales;
        this.pines = pines;
        this.alumnos = alumnos;
        this.usuarios = usuarios;
    }

    @GetMapping("/api/kiosco/terminales")
    List<Terminales.Resumen> terminales() {
        return terminales.listar();
    }

    record NuevaTerminal(String nombre) {
    }

    @PostMapping("/api/kiosco/terminales")
    ResponseEntity<?> crear(@RequestBody(required = false) NuevaTerminal pedido, Principal quien) {
        if (pedido == null || pedido.nombre() == null || pedido.nombre().isBlank() || pedido.nombre().strip().length() > 60) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("nombre: obligatorio, hasta 60 caracteres")));
        }
        Long actorId = usuarios.idDe(quien.getName()).orElse(null);
        Terminales.Nueva nueva = terminales.crear(pedido.nombre(), actorId, Auditoria.actor(actorId, quien.getName()));
        return ResponseEntity.created(URI.create("/api/kiosco/terminales/" + nueva.id())).body(nueva);
    }

    @PostMapping("/api/kiosco/terminales/{id}/codigo")
    ResponseEntity<?> nuevoCodigo(@PathVariable long id, Principal quien) {
        return ResponseEntity.of(terminales.nuevoCodigo(id, actor(quien)));
    }

    @PostMapping("/api/kiosco/terminales/{id}/revocar")
    ResponseEntity<?> revocar(@PathVariable long id, Principal quien) {
        return terminales.revocar(id, actor(quien)) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    // --------------------------------------------------------------- el alumno

    @GetMapping("/api/mi-kiosco")
    ResponseEntity<?> miKiosco(Principal quien) {
        return usuarios.idDe(quien.getName()).flatMap(alumnos::idPorUsuario)
                .<ResponseEntity<?>>map(alumno -> ResponseEntity.ok(pines.de(alumno)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** @param pin vacío o null = no cambiarlo */
    record MiConfiguracion(String pin, String alias, Boolean visible) {
    }

    @PutMapping("/api/mi-kiosco")
    ResponseEntity<?> configurar(@RequestBody(required = false) MiConfiguracion pedido, Principal quien) {
        var alumno = usuarios.idDe(quien.getName()).flatMap(alumnos::idPorUsuario);
        if (alumno.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (pedido == null || pedido.visible() == null) {
            return ResponseEntity.badRequest().body(Map.of("errores", List.of("visible: obligatorio")));
        }
        boolean cambiaPin = pedido.pin() != null && !pedido.pin().isBlank();
        List<String> errores = new java.util.ArrayList<>(PinesDeKiosco.erroresDeAlias(pedido.alias()));
        if (cambiaPin) {
            errores.addAll(PinesDeKiosco.errores(pedido.pin()));
        }
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        pines.configurar(alumno.get(), pedido.alias(), pedido.visible());
        if (cambiaPin) {
            pines.guardarPin(alumno.get(), pedido.pin(), actor(quien));
        }
        return ResponseEntity.noContent().build();
    }

    // --------------------------------------------------------------- la recepción

    record Pin(String pin) {
    }

    @PutMapping("/api/alumnos/{id}/pin-kiosco")
    ResponseEntity<?> pinDesdeElMostrador(@PathVariable long id, @RequestBody(required = false) Pin pedido, Principal quien) {
        if (alumnos.porId(id).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        List<String> errores = PinesDeKiosco.errores(pedido == null ? null : pedido.pin());
        if (!errores.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errores", errores));
        }
        pines.guardarPin(id, pedido.pin(), actor(quien));
        return ResponseEntity.noContent().build();
    }

    private String actor(Principal quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }
}
