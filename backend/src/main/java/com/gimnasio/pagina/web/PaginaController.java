package com.gimnasio.pagina.web;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.pagina.Contenido;
import com.gimnasio.pagina.ServicioPagina;
import com.gimnasio.pagina.Tema;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * La página pública (ADR-0009).
 *
 * <ul>
 *   <li>{@code GET /api/pagina}: público (la página que ve cualquiera).</li>
 *   <li>Borrador, publicar, historial: el diseñador y el superadmin.</li>
 *   <li>{@code PUT /api/pagina/tema} (colores y logo): <b>solo</b> el superadmin.</li>
 * </ul>
 * Los permisos los pone {@code SeguridadConfig}; acá no se repiten.
 */
@RestController
class PaginaController {

    /** Una página con 20 bloques llenos ocupa unos pocos KB: 64 KB es un techo holgado contra pedidos gigantes. */
    private static final int MAXIMO_BYTES = 64 * 1024;

    private final ServicioPagina pagina;
    private final ServicioUsuarios usuarios;
    private final JsonMapper json;

    PaginaController(ServicioPagina pagina, ServicioUsuarios usuarios, JsonMapper json) {
        this.pagina = pagina;
        this.usuarios = usuarios;
        this.json = json;
    }

    /** La página publicada. El navegador la puede guardar 1 minuto: un cambio publicado se ve enseguida. */
    @GetMapping("/api/pagina")
    ResponseEntity<ServicioPagina.PaginaPublica> publicada() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic()).body(pagina.publicada());
    }

    @GetMapping("/api/pagina/borrador")
    Map<String, Object> borrador() {
        ServicioPagina.Borrador borrador = pagina.borrador();
        return Map.of(
                "contenido", borrador.contenido(),
                "cambiosSinPublicar", borrador.cambiosSinPublicar(),
                "publicadaEn", borrador.publicadaEn() == null ? "" : borrador.publicadaEn(),
                "tema", pagina.tema());
    }

    @PutMapping("/api/pagina/borrador")
    ResponseEntity<?> guardarBorrador(@RequestBody(required = false) String cuerpo, Authentication quien) {
        if (cuerpo == null || cuerpo.isBlank()) {
            return errores(HttpStatus.BAD_REQUEST, List.of("contenido: falta el contenido"));
        }
        if (cuerpo.length() > MAXIMO_BYTES) {
            return errores(HttpStatus.PAYLOAD_TOO_LARGE, List.of("contenido: demasiado grande"));
        }
        Contenido contenido;
        try {
            contenido = json.readValue(cuerpo, Contenido.class);
        } catch (JacksonException e) {
            // Sin el detalle de Jackson (puede revelar nombres internos): un mensaje claro alcanza.
            return errores(HttpStatus.BAD_REQUEST, List.of("contenido: formato inválido o tipo de bloque desconocido"));
        }
        try {
            pagina.guardarBorrador(contenido, actor(quien));
            return ResponseEntity.noContent().build();
        } catch (ServicioPagina.ContenidoInvalido e) {
            return errores(HttpStatus.BAD_REQUEST, e.errores());
        }
    }

    @PostMapping("/api/pagina/publicar")
    ResponseEntity<?> publicar(Authentication quien) {
        try {
            pagina.publicar(actor(quien));
            return ResponseEntity.noContent().build();
        } catch (ServicioPagina.SinCambios e) {
            return errores(HttpStatus.CONFLICT, List.of("borrador: " + e.getMessage()));
        } catch (ServicioPagina.ContenidoInvalido e) {
            return errores(HttpStatus.BAD_REQUEST, e.errores());
        }
    }

    @GetMapping("/api/pagina/versiones")
    List<ServicioPagina.Version> versiones() {
        return pagina.versiones();
    }

    @PostMapping("/api/pagina/versiones/{id}/restaurar")
    ResponseEntity<?> restaurar(@PathVariable long id, Authentication quien) {
        try {
            return pagina.restaurar(id, actor(quien))
                    ? ResponseEntity.noContent().build()
                    : errores(HttpStatus.NOT_FOUND, List.of("id: esa versión no existe"));
        } catch (ServicioPagina.ContenidoInvalido e) {
            return errores(HttpStatus.BAD_REQUEST, e.errores());
        }
    }

    @PutMapping("/api/pagina/tema")
    ResponseEntity<?> guardarTema(@RequestBody(required = false) Tema tema, Authentication quien) {
        if (tema == null) {
            return errores(HttpStatus.BAD_REQUEST, List.of("tema: falta el tema"));
        }
        try {
            pagina.guardarTema(tema, actor(quien));
            return ResponseEntity.noContent().build();
        } catch (ServicioPagina.ContenidoInvalido e) {
            return errores(HttpStatus.BAD_REQUEST, e.errores());
        }
    }

    private String actor(Authentication quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }

    private static ResponseEntity<Map<String, Object>> errores(HttpStatus estado, List<String> errores) {
        return ResponseEntity.status(estado).body(Map.of("errores", errores));
    }
}
