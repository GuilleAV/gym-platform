package com.gimnasio.multimedia.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Si el archivo supera el máximo, Spring lo corta antes de llegar al controlador. Esto lo convierte en un 413 con
 * un mensaje claro, en el mismo formato que el resto de los errores.
 */
@RestControllerAdvice
class ArchivoMuyGrande {

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, Object>> muyGrande() {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("errores", List.of("archivo: la foto pesa más de 20 MB")));
    }
}
