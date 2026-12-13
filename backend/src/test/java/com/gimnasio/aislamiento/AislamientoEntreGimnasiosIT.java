package com.gimnasio.aislamiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.notificaciones.Correo;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;

/**
 * Paso 0.7: <b>suite de aislamiento entre gimnasios</b>. Si algo de acá falla, el build falla.
 *
 * <p>La promesa central del producto: <b>un gimnasio nunca ve ni toca datos de otro</b>. Los tests de
 * cada módulo ya prueban casos puntuales; esta suite lo prueba <b>para todo el sistema a la vez</b>:</p>
 * <ol>
 *   <li><b>Panel:</b> los endpoints del panel de la plataforma tampoco responden en el dominio de un gimnasio
 *       (los cubre la misma prueba de sesión cruzada; la separación completa panel ↔ gimnasio está en PanelSesionIT).</li>
 *   <li><b>Inventario:</b> lee de Spring todos los endpoints que existen. Si alguien agrega uno nuevo y no lo
 *       clasifica acá, el build falla. Así ningún endpoint queda afuera de las pruebas por olvido.</li>
 *   <li><b>Sesión cruzada:</b> con la sesión (y la sesión de ficha) de un gimnasio, llama a <b>cada</b>
 *       endpoint en el dominio de otro. Los privados tienen que rechazar; ninguno puede devolver datos ajenos.</li>
 *   <li><b>IDs ajenos (IDOR):</b> con permiso legítimo en su gimnasio, pedir el id de algo de otro gimnasio
 *       nunca devuelve ese dato.</li>
 *   <li><b>Base de datos:</b> el usuario MySQL de cada gimnasio solo tiene permisos sobre <b>su</b> base,
 *       para los N gimnasios que existan (no solo para dos elegidos).</li>
 * </ol>
 *
 * <p>Peor caso a propósito: la misma persona (mismo correo y misma contraseña) es administradora en los tres
 * gimnasios. Si el sistema confundiera los gimnasios, acá se notaría.</p>
 */
@Tag("aislamiento")
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AislamientoEntreGimnasiosIT extends MysqlPlataformaContenedor {

    /** Cómo se entra a cada endpoint. Define qué respuesta es aceptable desde otro gimnasio. */
    enum Acceso {
        /** Sin sesión (datos del gimnasio del dominio, el login, pedir el CSRF). */
        PUBLICO,
        /** Con la sesión de ficha que abre el enlace de la invitación. */
        INVITACION,
        /** Con sesión iniciada. */
        CON_SESION,
        /** Del panel de la plataforma (ADR-0003): solo existe en su dominio, nunca en el de un gimnasio. */
        PANEL
    }

    /**
     * TODOS los endpoints de la API. Al agregar uno nuevo, hay que sumarlo acá: el test
     * {@link #todoEndpointDeLaApiEstaClasificado()} falla hasta que se haga. Es a propósito.
     */
    private static final Map<String, Acceso> ENDPOINTS = new TreeMap<>(Map.ofEntries(
            Map.entry("GET /api/gimnasio", Acceso.PUBLICO),
            Map.entry("GET /api/gimnasio/bienvenida", Acceso.PUBLICO),
            Map.entry("GET /api/sesion/csrf", Acceso.PUBLICO),
            Map.entry("GET /api/sesion/actual", Acceso.PUBLICO),
            Map.entry("POST /api/sesion/ingresar", Acceso.PUBLICO),
            Map.entry("POST /api/sesion/clave/olvide", Acceso.PUBLICO),
            Map.entry("POST /api/sesion/clave/restablecer", Acceso.PUBLICO),
            Map.entry("POST /api/invitacion/abrir", Acceso.PUBLICO),
            Map.entry("POST /api/bienvenida/abrir", Acceso.PUBLICO),
            Map.entry("POST /api/bienvenida/aceptar", Acceso.PUBLICO),
            Map.entry("POST /api/soporte/canjear", Acceso.PUBLICO),
            Map.entry("GET /api/ficha", Acceso.INVITACION),
            Map.entry("PUT /api/ficha", Acceso.INVITACION),
            Map.entry("POST /api/ficha/enviar", Acceso.INVITACION),
            Map.entry("GET /api/sesion/yo", Acceso.CON_SESION),
            Map.entry("GET /api/inscripciones", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/{id}/reenviar-invitacion", Acceso.CON_SESION),
            Map.entry("GET /api/inscripcion/desafio", Acceso.PUBLICO),
            Map.entry("POST /api/inscripcion/solicitud", Acceso.PUBLICO),
            Map.entry("POST /api/inscripcion/confirmar", Acceso.PUBLICO),
            Map.entry("GET /api/inscripciones/solicitudes", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/solicitudes/{id}/aprobar", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/solicitudes/{id}/rechazar", Acceso.CON_SESION),
            Map.entry("GET /api/alumnos", Acceso.CON_SESION),
            Map.entry("GET /api/alumnos/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/alumnos/{id}", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/baja", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/reactivar", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/{id}/revision/aprobar", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/{id}/revision/corregir", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/{id}/revision/rechazar", Acceso.CON_SESION),
            Map.entry("POST /api/postulacion", Acceso.PUBLICO),
            Map.entry("GET /api/app/manifest.webmanifest", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/enrolar", Acceso.PUBLICO),
            Map.entry("GET /api/kiosco/terminal", Acceso.PUBLICO),
            Map.entry("GET /api/kiosco/tablero", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/entrada", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/abrir", Acceso.PUBLICO),
            Map.entry("GET /api/kiosco/yo/hoy", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/yo/sesiones", Acceso.PUBLICO),
            Map.entry("GET /api/kiosco/yo/sesiones/{id}", Acceso.PUBLICO),
            Map.entry("PUT /api/kiosco/yo/sesiones/{id}/series", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/yo/sesiones/{id}/terminar", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/yo/salir", Acceso.PUBLICO),
            Map.entry("POST /api/kiosco/yo/cerrar", Acceso.PUBLICO),
            Map.entry("GET /api/kiosco/terminales", Acceso.CON_SESION),
            Map.entry("POST /api/kiosco/terminales", Acceso.CON_SESION),
            Map.entry("POST /api/kiosco/terminales/{id}/codigo", Acceso.CON_SESION),
            Map.entry("POST /api/kiosco/terminales/{id}/revocar", Acceso.CON_SESION),
            Map.entry("GET /api/mi-kiosco", Acceso.CON_SESION),
            Map.entry("PUT /api/mi-kiosco", Acceso.CON_SESION),
            Map.entry("PUT /api/alumnos/{id}/pin-kiosco", Acceso.CON_SESION),
            Map.entry("GET /api/app/icono-{lado}.png", Acceso.PUBLICO),
            Map.entry("POST /api/postulacion/confirmar", Acceso.PUBLICO),
            Map.entry("GET /api/profesores/postulaciones", Acceso.CON_SESION),
            Map.entry("POST /api/profesores/postulaciones/{id}/aprobar", Acceso.CON_SESION),
            Map.entry("POST /api/profesores/postulaciones/{id}/rechazar", Acceso.CON_SESION),
            Map.entry("GET /api/profesores", Acceso.CON_SESION),
            Map.entry("GET /api/profesores/{usuarioId}", Acceso.CON_SESION),
            Map.entry("PUT /api/profesores/{usuarioId}", Acceso.CON_SESION),
            Map.entry("PUT /api/profesores/{usuarioId}/visible", Acceso.CON_SESION),
            Map.entry("GET /api/mi-perfil-profesor", Acceso.CON_SESION),
            Map.entry("PUT /api/mi-perfil-profesor", Acceso.CON_SESION),
            Map.entry("GET /api/inscripciones/{id}/ficha", Acceso.CON_SESION),
            Map.entry("PUT /api/inscripciones/{id}/ficha", Acceso.CON_SESION),
            Map.entry("POST /api/inscripciones/{id}/ficha/enviar", Acceso.CON_SESION),
            Map.entry("GET /api/personal", Acceso.CON_SESION),
            Map.entry("GET /api/ejercicios", Acceso.CON_SESION),
            Map.entry("GET /api/ejercicios/musculos", Acceso.CON_SESION),
            Map.entry("POST /api/ejercicios", Acceso.CON_SESION),
            Map.entry("PUT /api/ejercicios/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/ejercicios/{id}/visible", Acceso.CON_SESION),
            Map.entry("GET /api/rutinas/alumnos", Acceso.CON_SESION),
            Map.entry("GET /api/rutinas", Acceso.CON_SESION),
            Map.entry("POST /api/rutinas", Acceso.CON_SESION),
            Map.entry("GET /api/rutinas/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/rutinas/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/rutinas/{id}/borrador", Acceso.CON_SESION),
            Map.entry("DELETE /api/rutinas/{id}/borrador", Acceso.CON_SESION),
            Map.entry("POST /api/rutinas/{id}/publicar", Acceso.CON_SESION),
            Map.entry("PUT /api/rutinas/{id}/activa", Acceso.CON_SESION),
            Map.entry("GET /api/rutinas/progreso", Acceso.CON_SESION),
            Map.entry("GET /api/rutinas/progreso/{ejercicioId}", Acceso.CON_SESION),
            Map.entry("GET /api/mi-entrenamiento", Acceso.CON_SESION),
            Map.entry("POST /api/mi-entrenamiento/sesiones", Acceso.CON_SESION),
            Map.entry("GET /api/mi-entrenamiento/sesiones/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/mi-entrenamiento/sesiones/{id}/series", Acceso.CON_SESION),
            Map.entry("POST /api/mi-entrenamiento/sesiones/{id}/terminar", Acceso.CON_SESION),
            Map.entry("GET /api/mi-entrenamiento/progreso", Acceso.CON_SESION),
            Map.entry("GET /api/mi-entrenamiento/progreso/{ejercicioId}", Acceso.CON_SESION),
            Map.entry("POST /api/media", Acceso.CON_SESION),
            Map.entry("GET /api/pagina", Acceso.PUBLICO),
            Map.entry("GET /api/pagina/borrador", Acceso.CON_SESION),
            Map.entry("PUT /api/pagina/borrador", Acceso.CON_SESION),
            Map.entry("POST /api/pagina/publicar", Acceso.CON_SESION),
            Map.entry("GET /api/pagina/versiones", Acceso.CON_SESION),
            Map.entry("POST /api/pagina/versiones/{id}/restaurar", Acceso.CON_SESION),
            Map.entry("PUT /api/pagina/tema", Acceso.CON_SESION),
            Map.entry("GET /api/media", Acceso.CON_SESION),
            Map.entry("GET /api/media/{id}/{variante}", Acceso.PUBLICO),
            Map.entry("DELETE /api/media/{id}", Acceso.CON_SESION),
            Map.entry("GET /api/alumnos/{id}/cuenta", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/cobros", Acceso.CON_SESION),
            Map.entry("GET /api/alumnos/{id}/pagos/{pagoId}", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/pagos/{pagoId}/anular", Acceso.CON_SESION),
            Map.entry("GET /api/alumnos/{id}/bonificaciones", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/bonificaciones", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/bonificaciones/{bonificacionId}/anular", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/asistencia", Acceso.CON_SESION),
            Map.entry("GET /api/caja/turno", Acceso.CON_SESION),
            Map.entry("POST /api/caja/turno/abrir", Acceso.CON_SESION),
            Map.entry("POST /api/caja/turno/cerrar", Acceso.CON_SESION),
            Map.entry("GET /api/caja/turnos", Acceso.CON_SESION),
            Map.entry("GET /api/cobros/medios", Acceso.CON_SESION),
            Map.entry("PUT /api/cobros/medios/{id}", Acceso.CON_SESION),
            Map.entry("GET /api/cobros/configuracion", Acceso.CON_SESION),
            Map.entry("PUT /api/cobros/configuracion", Acceso.CON_SESION),
            Map.entry("POST /api/cobros/generar-cuotas", Acceso.CON_SESION),
            Map.entry("GET /api/alumnos/{id}/membresias", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/membresias", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/membresias/cambio", Acceso.CON_SESION),
            Map.entry("POST /api/alumnos/{id}/membresias/{membresiaId}/terminar", Acceso.CON_SESION),
            Map.entry("GET /api/planes", Acceso.CON_SESION),
            Map.entry("POST /api/planes", Acceso.CON_SESION),
            Map.entry("GET /api/planes/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/planes/{id}", Acceso.CON_SESION),
            Map.entry("PUT /api/planes/{id}/activo", Acceso.CON_SESION),
            Map.entry("POST /api/planes/{id}/precios", Acceso.CON_SESION),
            Map.entry("DELETE /api/planes/{id}/precios/{precioId}", Acceso.CON_SESION),
            Map.entry("POST /api/personal/invitar", Acceso.CON_SESION),
            Map.entry("POST /api/personal/{id}/reenviar", Acceso.CON_SESION),
            Map.entry("GET /api/panel/sesion/csrf", Acceso.PANEL),
            Map.entry("POST /api/panel/sesion/ingresar", Acceso.PANEL),
            Map.entry("GET /api/panel/sesion/yo", Acceso.PANEL),
            Map.entry("GET /api/panel/gimnasios", Acceso.PANEL),
            Map.entry("POST /api/panel/gimnasios", Acceso.PANEL),
            Map.entry("POST /api/panel/gimnasios/{id}/entrar", Acceso.PANEL),
            Map.entry("POST /api/panel/bienvenida/abrir", Acceso.PANEL),
            Map.entry("POST /api/panel/bienvenida/aceptar", Acceso.PANEL),
            Map.entry("GET /api/panel/disenadores", Acceso.PANEL),
            Map.entry("POST /api/panel/disenadores", Acceso.PANEL),
            Map.entry("PUT /api/panel/disenadores/{id}/gimnasios", Acceso.PANEL),
            Map.entry("GET /api/panel/tls/permitido", Acceso.PANEL)));

    private static final String CLAVE = "la-misma-clave-en-los-tres";
    private static final String ADMIN = "admin@ais.com";
    private static final String INTRUSO = "intruso@ais.com";

    /** Tres gimnasios y no dos: el código no puede suponer "el otro" gimnasio. */
    private final List<Gym> gimnasios = new ArrayList<>();

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioUsuarios usuarios;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapeos;

    /** Un gimnasio de la prueba, con un dato que lo identifica (el "marcador") y una inscripción suya. */
    record Gym(GimnasioActual actual, String host, String marcador, long inscripcionId, String token) {}

    @BeforeAll
    void preparar() throws Exception {
        for (String letra : List.of("a", "b", "c")) {
            String slug = "ais-" + letra;
            String host = slug + ".localhost";
            ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, "Ais " + letra.toUpperCase(), List.of(host)));
            GimnasioActual actual = new GimnasioActual(alta.gimnasioId(), slug, "Ais " + letra.toUpperCase(), ZoneId.of("UTC"));
            enGimnasio(actual, () -> {
                usuarios.crearActivoSiNoExiste(ADMIN, "Admin " + letra, CLAVE);
                usuarios.asignarRol(ADMIN, "ADMINISTRADOR");
                return null;
            });
            // Cada gimnasio tiene un número distinto de inscripciones previas: así los ids no coinciden por casualidad
            // y "pedir el id de otro gimnasio" es de verdad pedir algo que acá no existe.
            Cookie sesion = sesion(host);
            for (int i = 0; i < gimnasios.size() * 3; i++) {
                inscribir(host, sesion, "Relleno" + i, null);
            }
            String marcador = "Marcador" + letra.toUpperCase() + "xq";
            String email = "alumno-" + letra + "@ais.com";
            long id = inscribir(host, sesion, marcador, email);
            gimnasios.add(new Gym(actual, host, marcador, id, tokenDe(email, host)));
        }
    }

    // ---------------------------------------------------------------- 1. inventario

    @Test
    void todoEndpointDeLaApiEstaClasificado() {
        TreeSet<String> existentes = new TreeSet<>();
        mapeos.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(ruta -> ruta.startsWith("/api/"))
                .forEach(ruta -> info.getMethodsCondition().getMethods()
                        .forEach(metodo -> existentes.add(metodo.name() + " " + ruta))));

        assertThat(existentes)
                .as("""
                        Hay endpoints sin clasificar en la suite de aislamiento.
                        Agregalos a ENDPOINTS en AislamientoEntreGimnasiosIT (PUBLICO, INVITACION, CON_SESION o PANEL).""")
                .isSubsetOf(ENDPOINTS.keySet());
        assertThat(ENDPOINTS.keySet())
                .as("ENDPOINTS nombra rutas que ya no existen: sacalas de la lista")
                .isSubsetOf(existentes);
    }

    // ------------------------------------------------------------ 2. sesión cruzada

    /**
     * Para cada par (origen, destino) de gimnasios distintos y cada endpoint: llega con TODAS las credenciales del
     * origen (sesión de administrador y sesión de ficha) al dominio del destino.
     */
    @TestFactory
    Stream<DynamicTest> lasCredencialesDeUnGimnasioNoSirvenEnOtro() {
        List<DynamicTest> pruebas = new ArrayList<>();
        for (Gym origen : gimnasios) {
            for (Gym destino : gimnasios) {
                if (origen == destino) {
                    continue;
                }
                ENDPOINTS.forEach((endpoint, acceso) -> pruebas.add(DynamicTest.dynamicTest(
                        "%s → %s: %s".formatted(origen.actual().slug(), destino.actual().slug(), endpoint),
                        () -> probarCruzado(origen, destino, endpoint, acceso))));
                // logout no es un controlador (lo atiende Spring Security): se prueba aparte.
                pruebas.add(DynamicTest.dynamicTest(
                        "%s → %s: POST /api/sesion/salir no cierra la sesión del origen".formatted(origen.actual().slug(),
                                destino.actual().slug()),
                        () -> probarSalirCruzado(origen, destino)));
            }
        }
        return pruebas.stream();
    }

    private void probarCruzado(Gym origen, Gym destino, String endpoint, Acceso acceso) throws Exception {
        Cookie sesionOrigen = sesion(origen.host());
        // Las dos credenciales viajan en la misma cookie (__Host-SESION): se prueba cada una por separado.
        for (Cookie credencial : List.of(sesionOrigen, abrirFicha(origen))) {
            Cookie csrfDestino = csrf(destino.host()); // el CSRF del destino es válido: lo que se prueba es la sesión
            String[] partes = endpoint.split(" ", 2);
            // Cualquier variable de la ruta ({id}, {variante}…) se llena con el id de algo del ORIGEN.
            String ruta = partes[1].replaceAll("\\{[^}]+}", Long.toString(origen.inscripcionId()));
            MockHttpServletResponse respuesta = mvc.perform(request(HttpMethod.valueOf(partes[0]), "http://" + destino.host() + ruta)
                            .cookie(csrfDestino, credencial)
                            .header("X-XSRF-TOKEN", csrfDestino.getValue())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(cuerpoPara(endpoint, origen)))
                    .andReturn().getResponse();
            String cuerpo = respuesta.getContentAsString();

            if (acceso != Acceso.PUBLICO) {
                // Los del panel también: en el dominio de un gimnasio no existen.
                assertThat(respuesta.getStatus()).as("un endpoint privado rechaza credenciales de otro gimnasio")
                        .isIn(401, 403, 404);
            }
            for (Gym otro : gimnasios) {
                if (otro != destino) {
                    assertThat(cuerpo).as("la respuesta del dominio de %s no trae datos de %s", destino.actual().slug(),
                            otro.actual().slug()).doesNotContain(otro.marcador(), otro.actual().slug());
                }
            }
        }
        assertThat(sigueIntacta(origen, sesionOrigen)).as("la sesión del origen sigue funcionando en su gimnasio").isTrue();
    }

    private void probarSalirCruzado(Gym origen, Gym destino) throws Exception {
        Cookie sesionOrigen = sesion(origen.host());
        Cookie csrfDestino = csrf(destino.host());
        mvc.perform(post("http://" + destino.host() + "/api/sesion/salir").cookie(csrfDestino, sesionOrigen)
                .header("X-XSRF-TOKEN", csrfDestino.getValue()));
        assertThat(sigueIntacta(origen, sesionOrigen)).isTrue();
    }

    /**
     * Un cuerpo plausible para cada endpoint, con datos del ORIGEN (lo que intentaría un atacante). Los intentos
     * fallidos usan otro correo: con el del administrador, el limitador de intentos (que funciona) bloquearía su
     * cuenta y el resto de la suite no podría entrar.
     */
    private static String cuerpoPara(String endpoint, Gym origen) {
        return switch (endpoint) {
            case "POST /api/sesion/ingresar" -> "{\"email\":\"" + INTRUSO + "\",\"clave\":\"incorrecta\"}";
            case "POST /api/sesion/clave/olvide" -> "{\"email\":\"" + INTRUSO + "\"}";
            case "POST /api/sesion/clave/restablecer" -> "{\"email\":\"" + INTRUSO + "\",\"codigo\":\"000000\",\"clave\":\"nueva-clave\"}";
            case "POST /api/invitacion/abrir" -> "{\"token\":\"" + origen.token() + "\"}";
            case "POST /api/inscripciones" -> pedido("Intruso", null);
            default -> "{}";
        };
    }

    // --------------------------------------------------------------- 3. IDs ajenos

    @Test
    void conPermisoEnSuGimnasioNoPuedeLeerLaFichaDeOtroPorId() throws Exception {
        for (Gym propio : gimnasios) {
            Cookie sesion = sesion(propio.host());
            for (Gym ajeno : gimnasios) {
                if (ajeno == propio) {
                    continue;
                }
                MockHttpServletResponse respuesta = mvc.perform(get("http://" + propio.host() + "/api/inscripciones/"
                        + ajeno.inscripcionId() + "/ficha").cookie(sesion)).andReturn().getResponse();
                assertThat(respuesta.getContentAsString()).as("%s pide el id de una ficha de %s", propio.actual().slug(),
                        ajeno.actual().slug()).doesNotContain(ajeno.marcador());
            }
        }
    }

    @Test
    void elListadoDeFichasPendientesSoloTraeLasDelGimnasioPropio() throws Exception {
        for (Gym propio : gimnasios) {
            String cuerpo = mvc.perform(get("http://" + propio.host() + "/api/inscripciones").cookie(sesion(propio.host())))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(cuerpo).contains(propio.marcador());
            gimnasios.stream().filter(otro -> otro != propio)
                    .forEach(otro -> assertThat(cuerpo).doesNotContain(otro.marcador()));
        }
    }

    // ------------------------------------------------------------- 4. base de datos

    /**
     * Para TODOS los gimnasios del catálogo (no solo los de esta clase): su usuario MySQL tiene permisos
     * únicamente sobre su propia base, solo para leer y escribir filas, y ningún permiso global.
     */
    @Test
    void elUsuarioMysqlDeCadaGimnasioSoloTienePermisosSobreSuBase() throws Exception {
        try (Connection root = conexionRoot(); Statement sql = root.createStatement();
             ResultSet conexiones = sql.executeQuery(
                     "SELECT nombre_bd, usuario_bd FROM gym_platform.gimnasio_conexion WHERE estado = 'LISTA'")) {
            int revisados = 0;
            while (conexiones.next()) {
                String base = conexiones.getString(1);
                String usuario = conexiones.getString(2);
                String grantee = "'" + usuario + "'@'%'";
                // MySQL guarda el "_" del GRANT escapado (gym\_001): se quita la barra para comparar.
                List<String> bases = privilegios(root,
                        "SELECT DISTINCT REPLACE(TABLE_SCHEMA, '\\\\', '') FROM information_schema.SCHEMA_PRIVILEGES WHERE GRANTEE = ?",
                        grantee);
                assertThat(bases).as("bases a las que llega %s", usuario).containsExactly(base);
                assertThat(privilegios(root, "SELECT PRIVILEGE_TYPE FROM information_schema.SCHEMA_PRIVILEGES WHERE GRANTEE = ?", grantee))
                        .as("permisos de %s sobre su base", usuario)
                        .containsExactlyInAnyOrder("SELECT", "INSERT", "UPDATE", "DELETE");
                assertThat(privilegios(root, "SELECT PRIVILEGE_TYPE FROM information_schema.USER_PRIVILEGES WHERE GRANTEE = ?", grantee))
                        .as("permisos globales de %s", usuario)
                        .containsOnly("USAGE");
                revisados++;
            }
            assertThat(revisados).as("revisó al menos los gimnasios de esta clase").isGreaterThanOrEqualTo(gimnasios.size());
        }
    }

    private static List<String> privilegios(Connection root, String consulta, String grantee) throws Exception {
        try (PreparedStatement sql = root.prepareStatement(consulta)) {
            sql.setString(1, grantee);
            try (ResultSet filas = sql.executeQuery()) {
                List<String> valores = new ArrayList<>();
                while (filas.next()) {
                    valores.add(filas.getString(1));
                }
                return valores;
            }
        }
    }

    // -------------------------------------------------------------------- utilidades

    private boolean sigueIntacta(Gym gimnasio, Cookie sesion) throws Exception {
        return mvc.perform(get("http://" + gimnasio.host() + "/api/sesion/yo").cookie(sesion))
                .andReturn().getResponse().getStatus() == 200;
    }

    private Cookie sesion(String host) throws Exception {
        Cookie csrf = csrf(host);
        Cookie sesion = mvc.perform(post("http://" + host + "/api/sesion/ingresar").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ADMIN + "\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    /** Abre la ficha con el enlace de la invitación: devuelve la cookie de esa sesión de ficha. */
    private Cookie abrirFicha(Gym gimnasio) throws Exception {
        Cookie csrf = csrf(gimnasio.host());
        Cookie ficha = mvc.perform(post("http://" + gimnasio.host() + "/api/invitacion/abrir").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + gimnasio.token() + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(ficha).isNotNull();
        return ficha;
    }

    private Cookie csrf(String host) throws Exception {
        return mvc.perform(get("http://" + host + "/api/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private long inscribir(String host, Cookie sesion, String nombre, String email) throws Exception {
        Cookie csrf = csrf(host);
        String cuerpo = mvc.perform(post("http://" + host + "/api/inscripciones").cookie(csrf, sesion)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                        .content(pedido(nombre, email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) com.jayway.jsonpath.JsonPath.read(cuerpo, "$.id")).longValue();
    }

    private static String pedido(String nombre, String email) {
        return "{\"nombre\":\"%s\",\"apellido\":\"Prueba\",%s\"celular\":\"1155551234\",\"fechaNacimiento\":\"1990-01-01\"}"
                .formatted(nombre, email == null ? "" : "\"email\":\"" + email + "\",");
    }

    private static String tokenDe(String email, String host) {
        Correo correo = CorreosEnMemoria.ultimoPara(email).orElseThrow();
        Matcher enlace = Pattern.compile(Pattern.quote("http://" + host + "/invitacion#t=") + "([A-Za-z0-9_-]{43})")
                .matcher(correo.texto());
        assertThat(enlace.find()).as("el correo de invitación trae el token").isTrue();
        return enlace.group(1);
    }

    private static <T> T enGimnasio(GimnasioActual gimnasio, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, operacion);
    }
}
