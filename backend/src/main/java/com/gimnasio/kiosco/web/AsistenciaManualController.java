package com.gimnasio.kiosco.web;

import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.comercial.ReglaDeAcceso;
import com.gimnasio.inscripcion.DirectorioAlumnos;
import com.gimnasio.kiosco.Asistencias;

/**
 * {@code POST /api/alumnos/{id}/asistencia}: la recepción registra la entrada de quien llega sin usar la tablet
 * (ACC-01, carga manual). Va bajo /api/alumnos/**: ADMINISTRADOR y RECEPCION.
 *
 * <p>Si debe una cuota vencida, la entrada se registra igual (la recepción puede hacer una excepción, ACC-04), pero la
 * respuesta lo avisa para que lo vea quien atiende.</p>
 */
@RestController
class AsistenciaManualController {

    private final DirectorioAlumnos alumnos;
    private final Asistencias asistencias;
    private final ReglaDeAcceso reglaDeAcceso;

    AsistenciaManualController(DirectorioAlumnos alumnos, Asistencias asistencias, ReglaDeAcceso reglaDeAcceso) {
        this.alumnos = alumnos;
        this.asistencias = asistencias;
        this.reglaDeAcceso = reglaDeAcceso;
    }

    @PostMapping("/api/alumnos/{id}/asistencia")
    ResponseEntity<?> entrar(@PathVariable long id) {
        var alumno = alumnos.porId(id);
        if (alumno.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if ("INACTIVO".equals(alumno.get().estado())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("errores", java.util.List.of("está dado de baja: reactivalo primero")));
        }
        asistencias.entrar(id, null);
        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("debeVencida", reglaDeAcceso.debeVencida(id));
        return ResponseEntity.ok(respuesta);
    }
}
