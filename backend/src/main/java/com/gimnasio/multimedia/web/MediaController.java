package com.gimnasio.multimedia.web;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.multimedia.ServicioMedia;
import com.gimnasio.multimedia.imagen.ImagenInvalida;

/**
 * Las fotos del gimnasio (ADR-0004).
 *
 * <ul>
 *   <li>Subir, listar y borrar: el rol DISENADOR y el superadmin (lo exige {@code SeguridadConfig}). El administrador
 *       del gimnasio no: la página la maneja el diseñador.</li>
 *   <li>Ver una foto ({@code GET /api/media/{id}/{variante}}): las PÚBLICAS, cualquiera que entre al dominio del
 *       gimnasio (las usa la página pública); las PRIVADAS, solo quien puede administrar las fotos. Para todos los
 *       demás, una privada "no existe" (404): no se confirma que haya algo ahí.</li>
 * </ul>
 */
@RestController
class MediaController {

    private static final Map<String, Object> NO_ENCONTRADA = Map.of("type", "about:blank", "title", "Not Found", "status", 404);

    private final ServicioMedia media;
    private final ServicioUsuarios usuarios;

    MediaController(ServicioMedia media, ServicioUsuarios usuarios) {
        this.media = media;
        this.usuarios = usuarios;
    }

    @PostMapping(path = "/api/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<?> subir(@RequestParam("archivo") MultipartFile archivo,
            @RequestParam(name = "visibilidad", defaultValue = "PUBLICA") String visibilidad, Authentication quien)
            throws IOException {
        if (!"PUBLICA".equals(visibilidad) && !"PRIVADA".equals(visibilidad)) {
            return errores(HttpStatus.BAD_REQUEST, "visibilidad: PUBLICA o PRIVADA");
        }
        Long usuarioId = usuarios.idDe(quien.getName()).orElse(null);
        try {
            String id = media.subir(archivo.getBytes(), "PUBLICA".equals(visibilidad), usuarioId,
                    Auditoria.actor(usuarioId, quien.getName()));
            // 202 Accepted: "lo recibí, lo estoy procesando". El estado se consulta en la lista.
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("id", id, "estado", "PROCESANDO"));
        } catch (ImagenInvalida e) {
            return errores(HttpStatus.BAD_REQUEST, "archivo: " + e.getMessage());
        } catch (ServicioMedia.CuotaExcedida e) {
            return errores(HttpStatus.PAYLOAD_TOO_LARGE, "archivo: " + e.getMessage());
        }
    }

    @GetMapping("/api/media")
    List<ServicioMedia.Media> listar() {
        return media.listar();
    }

    @GetMapping("/api/media/{id}/{variante}")
    ResponseEntity<?> ver(@PathVariable String id, @PathVariable String variante, Authentication quien) throws IOException {
        var archivo = media.archivo(id, variante);
        if (archivo.isEmpty() || (!archivo.get().publica() && !puedeAdministrar(quien))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(NO_ENCONTRADA);
        }
        // Una foto nunca cambia (si se reemplaza, es otra con otro id): el navegador la puede guardar un año.
        CacheControl cache = archivo.get().publica()
                ? CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic().immutable()
                : CacheControl.noStore();
        return ResponseEntity.ok()
                .cacheControl(cache)
                .contentType(MediaType.parseMediaType(archivo.get().tipoContenido()))
                .contentLength(archivo.get().bytes())
                .body(new InputStreamResource(media.abrir(archivo.get())));
    }

    @DeleteMapping("/api/media/{id}")
    ResponseEntity<?> borrar(@PathVariable String id, Authentication quien) throws IOException {
        Long usuarioId = usuarios.idDe(quien.getName()).orElse(null);
        try {
            return media.borrar(id, Auditoria.actor(usuarioId, quien.getName()))
                    ? ResponseEntity.noContent().build()
                    : ResponseEntity.status(HttpStatus.NOT_FOUND).body(NO_ENCONTRADA);
        } catch (ServicioMedia.MediaEnUso e) {
            return errores(HttpStatus.CONFLICT, "id: " + e.getMessage());
        }
    }

    /** Los mismos roles que pueden subir y borrar (ver SeguridadConfig). */
    private static boolean puedeAdministrar(Authentication quien) {
        if (quien == null) {
            return false;
        }
        return quien.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .anyMatch(rol -> rol.equals("ROLE_DISENADOR") || rol.equals("ROLE_SUPERADMIN"));
    }

    private static ResponseEntity<Map<String, Object>> errores(HttpStatus estado, String error) {
        return ResponseEntity.status(estado).body(Map.of("errores", List.of(error)));
    }
}
