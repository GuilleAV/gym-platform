package com.gimnasio.kiosco.web;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.gimnasio.comercial.ReglaDeAcceso;
import com.gimnasio.entrenamiento.Entrenamientos;
import com.gimnasio.inscripcion.DirectorioAlumnos;
import com.gimnasio.kiosco.Asistencias;
import com.gimnasio.kiosco.Autorizaciones;
import com.gimnasio.kiosco.PinesDeKiosco;
import com.gimnasio.kiosco.Terminales;

/**
 * Lo que usa la tablet del kiosco (ADR-0016). No hay sesión de usuario: cada pedido trae la cookie de la TABLET
 * ({@value #COOKIE}) y, para lo de un alumno, el header {@value #AUTORIZACION} que abrió su PIN.
 *
 * <ul>
 *   <li>{@code POST /api/kiosco/enrolar} {@code {codigo}} → 204 + cookie de la tablet / 404</li>
 *   <li>{@code GET /api/kiosco/terminal} → el nombre de la tablet / 401 si no está autorizada</li>
 *   <li>{@code GET /api/kiosco/tablero} → presentes (solo alias de quien aceptó aparecer)</li>
 *   <li>{@code POST /api/kiosco/entrada} {@code {dni, pin}} → 200 / 401 "DNI o PIN incorrecto" / 429</li>
 *   <li>{@code POST /api/kiosco/abrir} {@code {dni | tarjeta, pin}} → la autorización temporal / 401 / 429</li>
 *   <li>{@code /api/kiosco/yo/**} → con la autorización: rutina, sesiones y series (lo mismo que el celular), salir y cerrar</li>
 * </ul>
 */
@RestController
class KioscoController {

    static final String COOKIE = "__Host-KIOSCO";
    static final String AUTORIZACION = "X-Kiosco-Autorizacion";
    private static final String DATOS_INCORRECTOS = "DNI o PIN incorrecto";

    private final Terminales terminales;
    private final PinesDeKiosco pines;
    private final Asistencias asistencias;
    private final Autorizaciones autorizaciones;
    private final DirectorioAlumnos alumnos;
    private final Entrenamientos entrenamientos;
    private final ReglaDeAcceso reglaDeAcceso;

    KioscoController(Terminales terminales, PinesDeKiosco pines, Asistencias asistencias, Autorizaciones autorizaciones,
            DirectorioAlumnos alumnos, Entrenamientos entrenamientos, ReglaDeAcceso reglaDeAcceso) {
        this.terminales = terminales;
        this.pines = pines;
        this.asistencias = asistencias;
        this.autorizaciones = autorizaciones;
        this.alumnos = alumnos;
        this.entrenamientos = entrenamientos;
        this.reglaDeAcceso = reglaDeAcceso;
    }

    record Codigo(String codigo) {
    }

    /**
     * La cookie de la tablet: HttpOnly (el JavaScript no la lee: un XSS no se la lleva), Secure, SameSite=Strict
     * (no viaja en pedidos que vienen de otros sitios) y __Host- (solo este dominio exacto). Dura un año.
     */
    @PostMapping("/api/kiosco/enrolar")
    ResponseEntity<?> enrolar(@RequestBody(required = false) Codigo pedido) {
        Optional<String> token = terminales.enrolar(pedido == null ? null : pedido.codigo());
        if (token.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "El código no sirve: puede que haya vencido (dura 10 minutos) o que ya se haya usado."));
        }
        ResponseCookie cookie = ResponseCookie.from(COOKIE, token.get()).httpOnly(true).secure(true).sameSite("Strict").path("/")
                .maxAge(Duration.ofDays(365)).build();
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.toString()).build();
    }

    @GetMapping("/api/kiosco/terminal")
    ResponseEntity<?> terminal(@CookieValue(name = COOKIE, required = false) String tablet) {
        return conTerminal(tablet, t -> ResponseEntity.ok(Map.of("nombre", t.nombre())));
    }

    @GetMapping("/api/kiosco/tablero")
    ResponseEntity<?> tablero(@CookieValue(name = COOKIE, required = false) String tablet) {
        return conTerminal(tablet, t -> ResponseEntity.ok(asistencias.tablero()));
    }

    record Identificacion(String dni, Long tarjeta, String pin) {
    }

    @PostMapping("/api/kiosco/entrada")
    ResponseEntity<?> entrada(@RequestBody(required = false) Identificacion pedido,
            @CookieValue(name = COOKIE, required = false) String tablet) {
        return conTerminal(tablet, t -> {
            if (pedido == null) {
                return incorrecto();
            }
            Optional<Long> alumno = alumnos.idActivoPorDni(pedido.dni());
            return switch (pines.verificar(alumno, t.id(), pedido.pin())) {
                case PinesDeKiosco.Verificacion.Correcto() -> {
                    // ACC-04: si el gimnasio lo configuró, quien debe una cuota vencida no entra (pasa por recepción).
                    Optional<String> bloqueo = reglaDeAcceso.motivoDeBloqueo(alumno.get());
                    if (bloqueo.isPresent()) {
                        yield ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", bloqueo.get(), "motivo", "DEUDA"));
                    }
                    asistencias.entrar(alumno.get(), t.id());
                    yield ResponseEntity.ok(Map.of("nombre", alumnos.porId(alumno.get()).orElseThrow().nombre()));
                }
                case PinesDeKiosco.Verificacion.Incorrecto() -> incorrecto();
                case PinesDeKiosco.Verificacion.Bloqueado(var segundos) -> bloqueado(segundos);
            };
        });
    }

    @PostMapping("/api/kiosco/abrir")
    ResponseEntity<?> abrir(@RequestBody(required = false) Identificacion pedido,
            @CookieValue(name = COOKIE, required = false) String tablet) {
        return conTerminal(tablet, t -> {
            if (pedido == null) {
                return incorrecto();
            }
            Optional<Long> alumno = pedido.tarjeta() != null ? asistencias.alumnoDeTarjeta(pedido.tarjeta())
                    : alumnos.idActivoPorDni(pedido.dni());
            return switch (pines.verificar(alumno, t.id(), pedido.pin())) {
                case PinesDeKiosco.Verificacion.Correcto() -> ResponseEntity.ok(Map.of(
                        "autorizacion", autorizaciones.abrir(alumno.get(), t.id()),
                        "nombre", alumnos.porId(alumno.get()).orElseThrow().nombre(),
                        "cierraSinUsoSegundos", Autorizaciones.SIN_USO.toSeconds()));
                case PinesDeKiosco.Verificacion.Incorrecto() -> incorrecto();
                case PinesDeKiosco.Verificacion.Bloqueado(var segundos) -> bloqueado(segundos);
            };
        });
    }

    // ----------------------------------------------------------------- con la autorización del alumno

    @GetMapping("/api/kiosco/yo/hoy")
    ResponseEntity<?> hoy(@CookieValue(name = COOKIE, required = false) String tablet,
            @RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        return comoAlumno(tablet, autorizacion, (alumno, t) -> ResponseEntity.ok(entrenamientos.hoy(alumno)));
    }

    record Empezar(Long diaId) {
    }

    @PostMapping("/api/kiosco/yo/sesiones")
    ResponseEntity<?> empezar(@RequestBody(required = false) Empezar pedido,
            @CookieValue(name = COOKIE, required = false) String tablet,
            @RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        return comoAlumno(tablet, autorizacion, (alumno, t) -> {
            if (pedido == null || pedido.diaId() == null) {
                return ResponseEntity.badRequest().body(Map.of("errores", List.of("diaId: obligatorio")));
            }
            return entrenamientos.empezar(alumno, pedido.diaId(), "KIOSCO")
                    .<ResponseEntity<?>>map(id -> ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id)))
                    .orElseGet(() -> ResponseEntity.notFound().build());
        });
    }

    @GetMapping("/api/kiosco/yo/sesiones/{id}")
    ResponseEntity<?> sesion(@PathVariable long id, @CookieValue(name = COOKIE, required = false) String tablet,
            @RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        return comoAlumno(tablet, autorizacion, (alumno, t) -> ResponseEntity.of(entrenamientos.ver(alumno, id)));
    }

    @PutMapping("/api/kiosco/yo/sesiones/{id}/series")
    ResponseEntity<?> serie(@PathVariable long id, @RequestBody(required = false) Entrenamientos.DatosSerie datos,
            @CookieValue(name = COOKIE, required = false) String tablet,
            @RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        return comoAlumno(tablet, autorizacion, (alumno, t) -> datos == null
                ? ResponseEntity.badRequest().body(Map.of("errores", List.of("faltan los datos")))
                : respuesta(entrenamientos.registrar(alumno, id, datos)));
    }

    record Terminar(Integer version) {
    }

    @PostMapping("/api/kiosco/yo/sesiones/{id}/terminar")
    ResponseEntity<?> terminar(@PathVariable long id, @RequestBody(required = false) Terminar pedido,
            @CookieValue(name = COOKIE, required = false) String tablet,
            @RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        return comoAlumno(tablet, autorizacion,
                (alumno, t) -> respuesta(entrenamientos.terminar(alumno, id, pedido == null ? null : pedido.version())));
    }

    /** "Me voy": salida comprobada, y se cierra la autorización. */
    @PostMapping("/api/kiosco/yo/salir")
    ResponseEntity<?> salir(@CookieValue(name = COOKIE, required = false) String tablet,
            @RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        return comoAlumno(tablet, autorizacion, (alumno, t) -> {
            asistencias.salir(alumno);
            autorizaciones.cerrar(autorizacion);
            return ResponseEntity.noContent().build();
        });
    }

    @PostMapping("/api/kiosco/yo/cerrar")
    ResponseEntity<?> cerrar(@RequestHeader(name = AUTORIZACION, required = false) String autorizacion) {
        autorizaciones.cerrar(autorizacion);
        return ResponseEntity.noContent().build();
    }

    // ----------------------------------------------------------------- ayuda

    private ResponseEntity<?> conTerminal(String tablet, Function<Terminales.Terminal, ResponseEntity<?>> accion) {
        return terminales.validar(tablet).<ResponseEntity<?>>map(accion)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Esta tablet no está autorizada como kiosco.", "motivo", "TERMINAL")));
    }

    private ResponseEntity<?> comoAlumno(String tablet, String autorizacion,
            BiFunction<Long, Terminales.Terminal, ResponseEntity<?>> accion) {
        return conTerminal(tablet, t -> autorizaciones.validar(autorizacion, t.id())
                .<ResponseEntity<?>>map(alumno -> accion.apply(alumno, t))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Se cerró por seguridad. Volvé a poner tu PIN.", "motivo", "AUTORIZACION"))));
    }

    private static ResponseEntity<?> incorrecto() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", DATOS_INCORRECTOS, "motivo", "PIN"));
    }

    private static ResponseEntity<?> bloqueado(long segundos) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, Long.toString(segundos))
                .body(Map.of("error", "Demasiados intentos. Probá de nuevo en " + Math.max(1, (segundos + 59) / 60) + " min.",
                        "segundos", segundos));
    }

    private static ResponseEntity<?> respuesta(Entrenamientos.Resultado resultado) {
        return switch (resultado) {
            case Entrenamientos.Resultado.Hecho(var version) -> ResponseEntity.ok(Map.of("version", version));
            case Entrenamientos.Resultado.NoEncontrada() -> ResponseEntity.notFound().build();
            case Entrenamientos.Resultado.Conflicto(var actual) -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Se actualizó desde otro dispositivo.", "version", actual));
            case Entrenamientos.Resultado.Invalido(var errores) -> ResponseEntity.badRequest().body(Map.of("errores", errores));
        };
    }
}
