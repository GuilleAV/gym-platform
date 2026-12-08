package com.gimnasio.comercial.web;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.comercial.Bonificaciones;
import com.gimnasio.comercial.Caja;
import com.gimnasio.comercial.Cobros;
import com.gimnasio.comercial.ConfiguracionCobros;
import com.gimnasio.comercial.CuentaCorriente;
import com.gimnasio.comercial.Cuotas;
import com.gimnasio.comercial.ReglasDeCobro;
import com.gimnasio.comercial.Resultado;
import com.gimnasio.identidad.ServicioUsuarios;

/**
 * Cuenta corriente, cobros, bonificaciones, caja y configuración de cobros (ADR-0018 pasos 3 a 7). Las reglas de rol
 * están en SeguridadConfig:
 *
 * <ul>
 *   <li>{@code /api/alumnos/{id}/cuenta}, {@code /cobros}, {@code /pagos/{pagoId}}, {@code GET /bonificaciones}:
 *       ADMINISTRADOR y RECEPCION.</li>
 *   <li>Anular un cobro, cargar o anular una bonificación: solo ADMINISTRADOR.</li>
 *   <li>{@code /api/caja/turno/**}: ADMINISTRADOR y RECEPCION (cada uno su caja). {@code GET /api/caja/turnos}: solo
 *       ADMINISTRADOR.</li>
 *   <li>{@code GET /api/cobros/medios}: ADMINISTRADOR y RECEPCION. El resto de {@code /api/cobros/**}: ADMINISTRADOR.</li>
 * </ul>
 */
@RestController
class CobrosController {

    private final CuentaCorriente cuentas;
    private final Cobros cobros;
    private final Bonificaciones bonificaciones;
    private final Caja caja;
    private final ConfiguracionCobros configuracion;
    private final Cuotas cuotas;
    private final ServicioUsuarios usuarios;

    CobrosController(CuentaCorriente cuentas, Cobros cobros, Bonificaciones bonificaciones, Caja caja,
            ConfiguracionCobros configuracion, Cuotas cuotas, ServicioUsuarios usuarios) {
        this.cuentas = cuentas;
        this.cobros = cobros;
        this.bonificaciones = bonificaciones;
        this.caja = caja;
        this.configuracion = configuracion;
        this.cuotas = cuotas;
        this.usuarios = usuarios;
    }

    // ------------------------------------------------------------------ cuenta y cobros

    @GetMapping("/api/alumnos/{id}/cuenta")
    ResponseEntity<CuentaCorriente.Cuenta> cuenta(@PathVariable long id) {
        return ResponseEntity.of(cuentas.de(id));
    }

    @PostMapping("/api/alumnos/{id}/cobros")
    ResponseEntity<?> cobrar(@PathVariable long id, @RequestBody(required = false) Cobros.Pedido pedido, Principal quien) {
        if (pedido == null) {
            return errores(List.of("faltan los datos"));
        }
        List<String> errores = Cobros.errores(pedido);
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        Resultado r = cobros.cobrar(id, pedido, actor(quien));
        if (r.estado() != Resultado.Estado.OK) {
            return responder(r);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(cobros.recibo(id, r.id()).orElseThrow());
    }

    @GetMapping("/api/alumnos/{id}/pagos/{pagoId}")
    ResponseEntity<Cobros.Recibo> recibo(@PathVariable long id, @PathVariable long pagoId) {
        return ResponseEntity.of(cobros.recibo(id, pagoId));
    }

    record Motivo(String motivo) {
    }

    @PostMapping("/api/alumnos/{id}/pagos/{pagoId}/anular")
    ResponseEntity<?> anular(@PathVariable long id, @PathVariable long pagoId, @RequestBody(required = false) Motivo m,
            Principal quien) {
        return responder(cobros.anular(id, pagoId, m == null ? null : m.motivo(), actor(quien)));
    }

    // ------------------------------------------------------------------ bonificaciones

    @GetMapping("/api/alumnos/{id}/bonificaciones")
    List<Bonificaciones.Bonificacion> bonificaciones(@PathVariable long id) {
        return bonificaciones.deAlumno(id);
    }

    @PostMapping("/api/alumnos/{id}/bonificaciones")
    ResponseEntity<?> bonificar(@PathVariable long id, @RequestBody(required = false) Bonificaciones.Pedido pedido,
            Principal quien) {
        if (pedido == null) {
            return errores(List.of("faltan los datos"));
        }
        List<String> errores = pedido.errores();
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        Resultado r = bonificaciones.crear(id, pedido, actor(quien));
        return r.estado() == Resultado.Estado.OK
                ? ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", r.id())) : responder(r);
    }

    @PostMapping("/api/alumnos/{id}/bonificaciones/{bonificacionId}/anular")
    ResponseEntity<?> anularBonificacion(@PathVariable long id, @PathVariable long bonificacionId, Principal quien) {
        return responder(bonificaciones.anular(id, bonificacionId, actor(quien)));
    }

    // ------------------------------------------------------------------ caja

    @GetMapping("/api/caja/turno")
    ResponseEntity<Caja.Turno> miTurno(Principal quien) {
        return caja.abiertoDe(actor(quien)).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    record Monto(BigDecimal monto) {
    }

    @PostMapping("/api/caja/turno/abrir")
    ResponseEntity<?> abrirCaja(@RequestBody(required = false) Monto m, Principal quien) {
        Resultado r = caja.abrir(actor(quien), m == null ? null : m.monto());
        return r.estado() == Resultado.Estado.OK
                ? ResponseEntity.status(HttpStatus.CREATED).body(caja.abiertoDe(actor(quien)).orElseThrow()) : responder(r);
    }

    @PostMapping("/api/caja/turno/cerrar")
    ResponseEntity<?> cerrarCaja(@RequestBody(required = false) Monto m, Principal quien) {
        return responder(caja.cerrar(actor(quien), m == null ? null : m.monto()));
    }

    @GetMapping("/api/caja/turnos")
    List<Caja.Turno> turnos() {
        return caja.ultimos(30);
    }

    // ------------------------------------------------------------------ configuración (administrador)

    @GetMapping("/api/cobros/medios")
    List<Cobros.Medio> medios() {
        return cobros.medios();
    }

    record ConfigMedio(Boolean activo, BigDecimal recargoPorcentaje) {
    }

    @PutMapping("/api/cobros/medios/{id}")
    ResponseEntity<?> configurarMedio(@PathVariable long id, @RequestBody(required = false) ConfigMedio c, Principal quien) {
        if (c == null) {
            return errores(List.of("faltan los datos"));
        }
        return responder(cobros.configurarMedio(id, c.activo(), c.recargoPorcentaje(), actor(quien)));
    }

    /** Los parámetros como los ve la pantalla: el recargo como lista de tramos. */
    record Tramo(Integer dia, String tipo, BigDecimal valor) {
    }

    record Parametros(Integer diaGeneracion, Integer diaVencimiento, List<Tramo> recargoTramos,
            Integer diaCorteIngresoTardio, Boolean bloquearPorDeuda, Integer diasTolerancia) {
    }

    @GetMapping("/api/cobros/configuracion")
    Parametros configuracion() {
        ConfiguracionCobros.Parametros p = configuracion.parametros();
        return new Parametros(p.diaGeneracion(), p.diaVencimiento(),
                p.recargoTramos().stream().map(t -> new Tramo(t.dia(), t.tipo().name(), t.valor())).toList(),
                p.diaCorteIngresoTardio(), p.bloquearPorDeuda(), p.diasTolerancia());
    }

    @PutMapping("/api/cobros/configuracion")
    ResponseEntity<?> guardarConfiguracion(@RequestBody(required = false) Parametros p, Principal quien) {
        if (p == null || p.diaGeneracion() == null || p.diaVencimiento() == null || p.recargoTramos() == null
                || p.diaCorteIngresoTardio() == null || p.bloquearPorDeuda() == null || p.diasTolerancia() == null) {
            return errores(List.of("faltan datos: se mandan todos los parámetros juntos"));
        }
        List<ReglasDeCobro.Tramo> tramos;
        try {
            tramos = p.recargoTramos().stream().map(t -> new ReglasDeCobro.Tramo(t.dia(),
                    ReglasDeCobro.TipoValor.valueOf(t.tipo().strip().toUpperCase(Locale.ROOT)), t.valor())).toList();
        } catch (RuntimeException malo) {
            return errores(List.of("recargoTramos: cada tramo lleva día, tipo (PORCENTAJE o MONTO) y valor"));
        }
        ConfiguracionCobros.Parametros nuevos = new ConfiguracionCobros.Parametros(p.diaGeneracion(), p.diaVencimiento(),
                tramos, p.diaCorteIngresoTardio(), p.bloquearPorDeuda(), p.diasTolerancia());
        List<String> errores = nuevos.errores();
        if (!errores.isEmpty()) {
            return errores(errores);
        }
        configuracion.guardar(nuevos, actor(quien));
        return ResponseEntity.noContent().build();
    }

    /** Genera ya las cuotas del mes que falten (lo mismo que hace el job de la madrugada). */
    @PostMapping("/api/cobros/generar-cuotas")
    Map<String, Integer> generarCuotas() {
        return Map.of("creadas", cuotas.generarDelMes());
    }

    // ------------------------------------------------------------------ auxiliares

    private static ResponseEntity<?> responder(Resultado r) {
        return switch (r.estado()) {
            case OK -> ResponseEntity.noContent().build();
            case NO_EXISTE -> ResponseEntity.notFound().build();
            case INVALIDO -> errores(List.of(r.error()));
            case CONFLICTO -> ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("errores", List.of(r.error())));
        };
    }

    private static ResponseEntity<?> errores(List<String> errores) {
        return ResponseEntity.badRequest().body(Map.of("errores", errores));
    }

    private String actor(Principal quien) {
        return Auditoria.actor(usuarios.idDe(quien.getName()).orElse(null), quien.getName());
    }
}
