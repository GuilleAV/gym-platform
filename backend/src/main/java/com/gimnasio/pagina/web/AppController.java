package com.gimnasio.pagina.web;

import java.time.Duration;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.pagina.AppInstalable;

/**
 * La app instalable de cada gimnasio (ADR-0015). Públicos: el navegador los pide antes de que haya sesión.
 *
 * <ul>
 *   <li>{@code GET /api/app/manifest.webmanifest} → nombre, color e íconos del gimnasio del dominio</li>
 *   <li>{@code GET /api/app/icono-{180|192|512}.png} → PNG</li>
 * </ul>
 */
@RestController
class AppController {

    private static final MediaType MANIFIESTO = MediaType.parseMediaType("application/manifest+json");

    private final AppInstalable app;

    AppController(AppInstalable app) {
        this.app = app;
    }

    /** Una hora en caché: un cambio de nombre o color llega a los celulares el mismo día. */
    @GetMapping("/api/app/manifest.webmanifest")
    ResponseEntity<Map<String, Object>> manifiesto() {
        return ResponseEntity.ok().contentType(MANIFIESTO)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic()).body(app.manifiesto());
    }

    /** Un día en caché; el manifiesto los pide con ?v= (cambia con el tema), así un logo nuevo se ve enseguida. */
    @GetMapping("/api/app/icono-{lado}.png")
    ResponseEntity<byte[]> icono(@PathVariable int lado) {
        return app.icono(lado)
                .map(png -> ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic()).body(png))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).build());
    }
}
