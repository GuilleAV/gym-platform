package com.gimnasio.panel.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.identidad.DisenadoresDePlataforma;
import com.gimnasio.identidad.InvitacionesDePersonal;
import com.gimnasio.panel.AltaConAdministrador;
import com.gimnasio.panel.NuevoGimnasio;
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.plataforma.ResumenGimnasio;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Los gimnasios desde el panel del superadmin: la lista y "Nuevo gimnasio" (UC-01).
 *
 * <p>Solo responde en el dominio del panel y con el rol SUPERADMIN (lo exige la cadena de seguridad del panel).</p>
 */
@RestController
class PanelGimnasiosController {

    private final Gimnasios gimnasios;
    private final AltaConAdministrador alta;
    private final DisenadoresDePlataforma disenadores;

    PanelGimnasiosController(Gimnasios gimnasios, AltaConAdministrador alta, DisenadoresDePlataforma disenadores) {
        this.gimnasios = gimnasios;
        this.alta = alta;
        this.disenadores = disenadores;
    }

    /** El superadmin ve todos; un diseñador de la plataforma, solo los que tiene asignados (ADR-0009 §5). */
    @GetMapping("/api/panel/gimnasios")
    List<ResumenGimnasio> listar(Authentication quien) {
        if (esDisenador(quien)) {
            List<Long> asignados = disenadores.gimnasiosDe(quien.getName());
            return gimnasios.listar().stream().filter(g -> asignados.contains(g.id())).toList();
        }
        return gimnasios.listar();
    }

    static boolean esDisenador(Authentication quien) {
        return quien.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_DISENADOR"));
    }

    @PostMapping("/api/panel/gimnasios")
    ResponseEntity<?> crear(@RequestBody(required = false) NuevoGimnasio pedido, Authentication superadmin,
            HttpServletRequest request) throws Exception {
        if (pedido == null) {
            return errores(HttpStatus.BAD_REQUEST, List.of("cuerpo: falta el pedido"));
        }
        List<String> errores = pedido.errores();
        if (!errores.isEmpty()) {
            return errores(HttpStatus.BAD_REQUEST, errores);
        }
        try {
            AltaConAdministrador.Resultado resultado = alta.crear(pedido, superadmin.getName(),
                    new AltaConAdministrador.EsquemaYPuerto(request.getScheme(), request.getServerPort()));
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "id", resultado.gimnasioId(),
                    "slug", resultado.slug(),
                    "url", resultado.enlaceBase(),
                    "invitacionEnviada", true));
        } catch (AltaConAdministrador.SlugExistente e) {
            return errores(HttpStatus.CONFLICT, List.of("slug: " + e.getMessage()));
        } catch (InvitacionesDePersonal.CuentaExistente e) {
            return errores(HttpStatus.CONFLICT, List.of("emailAdministrador: " + e.getMessage()));
        } catch (IllegalArgumentException e) {
            // Mensajes del alta pensados para el superadmin (dominio inválido o de otro gimnasio), sin datos internos.
            return errores(HttpStatus.BAD_REQUEST, List.of("dominio: " + e.getMessage()));
        }
    }

    private static ResponseEntity<Map<String, Object>> errores(HttpStatus estado, List<String> errores) {
        return ResponseEntity.status(estado).body(Map.of("errores", errores));
    }
}
