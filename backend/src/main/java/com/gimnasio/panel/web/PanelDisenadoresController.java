package com.gimnasio.panel.web;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.DisenadoresDePlataforma;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.notificaciones.Correos;
import com.gimnasio.panel.AltaConAdministrador;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Los diseñadores de la plataforma, desde el panel (ADR-0009 §5). Solo el superadmin: los invita y les asigna
 * gimnasios. (Lo exige la cadena de seguridad del panel.)
 */
@RestController
class PanelDisenadoresController {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final DisenadoresDePlataforma disenadores;
    private final Correos correos;

    PanelDisenadoresController(DisenadoresDePlataforma disenadores, Correos correos) {
        this.disenadores = disenadores;
        this.correos = correos;
    }

    record Invitacion(String email, String nombre) {
    }

    record Asignacion(List<Long> gimnasios) {
    }

    @GetMapping("/api/panel/disenadores")
    List<DisenadoresDePlataforma.Disenador> listar() {
        return disenadores.listar();
    }

    @PostMapping("/api/panel/disenadores")
    ResponseEntity<?> invitar(@RequestBody(required = false) Invitacion pedido, HttpServletRequest request) {
        if (pedido == null || pedido.email() == null || !EMAIL.matcher(pedido.email().strip()).matches()
                || pedido.nombre() == null || pedido.nombre().isBlank() || pedido.nombre().strip().length() > 150) {
            return errores(HttpStatus.BAD_REQUEST, "email y nombre: un correo válido y un nombre de hasta 150 caracteres");
        }
        String token;
        try {
            token = disenadores.invitar(pedido.email().strip(), pedido.nombre());
        } catch (DisenadoresDePlataforma.CuentaExistente e) {
            return errores(HttpStatus.CONFLICT, "email: " + e.getMessage());
        }
        // El enlace va al dominio del PANEL (donde vive la cuenta), con el mismo esquema y puerto por el que entró.
        String enlace = new AltaConAdministrador.EsquemaYPuerto(request.getScheme(), request.getServerPort())
                .urlPara(request.getServerName()) + "/bienvenida#t=" + token;
        correos.enviar(new Correo(pedido.email().strip(), "Te invitaron a diseñar páginas de gimnasios", """
                Hola %s,

                Te invitaron como diseñador/a de la plataforma: vas a poder cambiar las fotos y los textos de las páginas
                de los gimnasios que te asignen. Para activar tu cuenta, entrá a este enlace y elegí tu contraseña:

                %s

                El enlace vence en %d días y sirve una sola vez.
                """.formatted(pedido.nombre().strip(), enlace, DisenadoresDePlataforma.VIGENCIA.toDays())));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("invitacionEnviada", true));
    }

    @PutMapping("/api/panel/disenadores/{id}/gimnasios")
    ResponseEntity<?> asignar(@PathVariable long id, @RequestBody(required = false) Asignacion pedido) {
        if (pedido == null || pedido.gimnasios() == null || pedido.gimnasios().size() > 500) {
            return errores(HttpStatus.BAD_REQUEST, "gimnasios: la lista de gimnasios");
        }
        try {
            return disenadores.asignar(id, pedido.gimnasios())
                    ? ResponseEntity.noContent().build()
                    : errores(HttpStatus.NOT_FOUND, "id: no es un diseñador de la plataforma");
        } catch (IllegalArgumentException e) {
            return errores(HttpStatus.BAD_REQUEST, "gimnasios: alguno no existe");
        }
    }

    private static ResponseEntity<Map<String, Object>> errores(HttpStatus estado, String error) {
        return ResponseEntity.status(estado).body(Map.of("errores", List.of(error)));
    }
}
