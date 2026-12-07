package com.gimnasio.operaciones.demo;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.gimnasio.inscripcion.CorreoYaRegistrado;
import com.gimnasio.inscripcion.DatosMostrador;
import com.gimnasio.inscripcion.ServicioInscripcion;
import com.gimnasio.inscripcion.SolicitudesWeb;
import com.gimnasio.multimedia.ProcesadorDeMedia;
import com.gimnasio.multimedia.ServicioMedia;
import com.gimnasio.pagina.Bloque;
import com.gimnasio.pagina.Contenido;
import com.gimnasio.pagina.ServicioPagina;
import com.gimnasio.pagina.Tema;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;

/**
 * Contenido de ejemplo para mostrar el sistema (solo perfil demo, {@code gym.demo.contenido=true}).
 *
 * <p>A Gym Norte, Power Fit y DARE Training les arma la página pública con fotos, colores y logo, carga algunos alumnos con la
 * ficha pendiente y deja solicitudes de la web en la bandeja. Las "fotos" son ilustraciones generadas por código
 * ({@code resources/demo/fotos}), no fotos de terceros.</p>
 *
 * <p><b>Una sola vez:</b> si el gimnasio ya tiene la página publicada, no toca nada. Así no pisa lo que cambiaste
 * mostrando el sistema. Para volver a empezar, se borra la base y se reinicia.</p>
 *
 * <p>Usa solo las puertas públicas de cada módulo (lo mismo que haría una persona desde las pantallas).</p>
 */
@Component
@Order(50) // después de los gimnasios (10), los usuarios (20) y el superadmin (30) de ejemplo
@ConditionalOnProperty(name = "gym.demo.contenido", havingValue = "true")
class ContenidoDemo implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ContenidoDemo.class);
    private static final String ACTOR = "demo";

    /** Lo que cambia de un gimnasio de ejemplo a otro. */
    record Perfil(String slug, String colorPrincipal, String colorSecundario, String modo, String logo, String titulo,
            String frase, String quienesSomos, String direccion, String whatsapp, String instagram,
            List<String> fotosPortada, List<Bloque.Actividades.Actividad> actividades,
            List<Bloque.Horarios.Franja> horarios, List<Bloque.Planes.Plan> planes,
            List<Bloque.Profesores.Profesor> profesores) {

        String admin() {
            return "admin@" + slug + ".localhost";
        }

        String urlBase() {
            return "http://" + slug + ".localhost:4200";
        }
    }

    /** Las actividades usan nombres de ilustración (sala, funcional…); al cargar se cambian por el id de la foto. */
    private static Bloque.Actividades.Actividad actividad(String nombre, String descripcion, String foto) {
        return new Bloque.Actividades.Actividad(nombre, descripcion, foto);
    }

    private static final List<Bloque.Horarios.Franja> HORARIO_COMUN = List.of(
            new Bloque.Horarios.Franja("Lunes a viernes", "7 a 23 h"),
            new Bloque.Horarios.Franja("Sábados", "9 a 18 h"),
            new Bloque.Horarios.Franja("Domingos y feriados", "Cerrado"));

    private static final List<Bloque.Profesores.Profesor> EQUIPO_COMUN = List.of(
            new Bloque.Profesores.Profesor("Laura Gómez", "Funcional y movilidad", null),
            new Bloque.Profesores.Profesor("Martín Ríos", "Musculación", null),
            new Bloque.Profesores.Profesor("Sofía Paz", "Spinning y yoga", null));

    static final List<Perfil> PERFILES = List.of(
            new Perfil("gym-norte", "#1D4ED8", "#F59E0B", "CLARO", "logo-gym-norte.png", "Entrená a tu ritmo",
                    "Sala de musculación, funcional y spinning en el corazón del barrio.",
                    "Somos un gimnasio de barrio con más de 10 años acompañando a vecinos de todas las edades. "
                            + "Profes que te conocen por tu nombre, equipos nuevos y un ambiente donde nadie se siente fuera de lugar.",
                    "Av. Siempreviva 742, Buenos Aires", "5491155550001", "gymnorte.demo",
                    List.of("sala", "funcional", "spinning"),
                    List.of(actividad("Musculación", "Sala completa con máquinas y peso libre.", "sala"),
                            actividad("Funcional", "Clases en grupo de 45 minutos, todos los niveles.", "funcional"),
                            actividad("Spinning", "Música, luces y mucha energía.", "spinning"),
                            actividad("Yoga", "Movilidad, respiración y fuerza.", "yoga")),
                    HORARIO_COMUN,
                    List.of(new Bloque.Planes.Plan("Libre", "$32.000 por mes", "Sala y todas las clases"),
                            new Bloque.Planes.Plan("3 veces por semana", "$26.000 por mes", "Sala o clases, a elección"),
                            new Bloque.Planes.Plan("Pase diario", "$5.000", "Un día, todo incluido")),
                    EQUIPO_COMUN),
            new Perfil("power-fit", "#DC2626", "#111827", "CLARO", "logo-power-fit.png", "Más fuerte cada día",
                    "Entrenamiento de fuerza y cardio con seguimiento personalizado.",
                    "En Power Fit creemos que el entrenamiento tiene que ser medible: armamos tu plan, lo seguimos "
                            + "semana a semana y lo ajustamos con vos. Fuerza, cardio y movilidad en un solo lugar.",
                    "Calle Falsa 123, Córdoba", "5493515550002", "powerfit.demo",
                    List.of("pesas", "cardio", "yoga"),
                    List.of(actividad("Musculación", "Sala completa con máquinas y peso libre.", "sala"),
                            actividad("Funcional", "Clases en grupo de 45 minutos, todos los niveles.", "funcional"),
                            actividad("Spinning", "Música, luces y mucha energía.", "spinning"),
                            actividad("Yoga", "Movilidad, respiración y fuerza.", "yoga")),
                    HORARIO_COMUN,
                    List.of(new Bloque.Planes.Plan("Mensual", "$35.000 por mes", "Acceso libre + plan personalizado"),
                            new Bloque.Planes.Plan("Trimestral", "$95.000", "Tres meses, con evaluación mensual")),
                    EQUIPO_COMUN),
            // DARE Training: el gimnasio de la demo. Marca negra con verde lima (de su Instagram público): pone a
            // prueba el modo oscuro y el contraste automático (sobre lima, el texto va negro). La dirección y el
            // WhatsApp se confirman con el gimnasio: hasta entonces, solo la ciudad y sin WhatsApp.
            new Perfil("dare", "#96F500", "#FFFFFF", "OSCURO", "logo-dare.png", "Desafiate. Atrevete. Reinventate. Entrená.",
                    "Sala con instructores, kickboxing, jiu jitsu, boxeo y zumba. Somos la familia DARE.",
                    "En DARE entrenamos como familia: profes que te acompañan en la sala y clases para todos los "
                            + "niveles. Vení como estés, el resto lo hacemos juntos.",
                    "Reconquista", null, "gimnasio_dare_training",
                    List.of("pesas", "sala", "funcional"),
                    List.of(actividad("Sala con instructores", "Musculación con un profe que te arma y corrige la rutina.", "sala"),
                            actividad("Kickboxing", "Técnica, cardio y mucha descarga.", "funcional"),
                            actividad("Jiu jitsu", "Defensa personal y trabajo en el piso.", "yoga"),
                            actividad("Boxeo", "Golpes, guardia y estado físico.", "cardio"),
                            actividad("Zumba", "Baile y energía para arrancar el día.", "spinning")),
                    List.of(new Bloque.Horarios.Franja("Lunes a viernes", "6 a 22 h"),
                            new Bloque.Horarios.Franja("Sábados", "14 a 17 h · sala libre"),
                            new Bloque.Horarios.Franja("Domingos y feriados", "Cerrado")),
                    List.of(new Bloque.Planes.Plan("Sala libre", "Consultá en recepción", "Sala con instructores"),
                            new Bloque.Planes.Plan("Clases", "Consultá en recepción", "Kickboxing, jiu jitsu, boxeo o zumba")),
                    List.of(new Bloque.Profesores.Profesor("Instructor de sala", "Musculación", null),
                            new Bloque.Profesores.Profesor("Profe de kickboxing", "Kickboxing", null),
                            new Bloque.Profesores.Profesor("Profe de jiu jitsu", "Jiu jitsu", null))));

    private final Gimnasios gimnasios;
    private final ServicioMedia media;
    private final ProcesadorDeMedia procesador;
    private final ServicioPagina paginas;
    private final ServicioInscripcion inscripciones;
    private final SolicitudesWeb solicitudes;

    ContenidoDemo(Gimnasios gimnasios, ServicioMedia media, ProcesadorDeMedia procesador, ServicioPagina paginas,
            ServicioInscripcion inscripciones, SolicitudesWeb solicitudes) {
        this.gimnasios = gimnasios;
        this.media = media;
        this.procesador = procesador;
        this.paginas = paginas;
        this.inscripciones = inscripciones;
        this.solicitudes = solicitudes;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        for (Perfil perfil : PERFILES) {
            gimnasios.activoPorSlug(perfil.slug()).ifPresent(gimnasio -> {
                try {
                    if (cargar(gimnasio, perfil)) {
                        LOG.info("Contenido de ejemplo listo en {}", perfil.slug());
                    }
                } catch (Exception e) {
                    // Un problema con el contenido de ejemplo no puede frenar el arranque.
                    LOG.warn("No se pudo cargar el contenido de ejemplo en {}: {}", perfil.slug(), e.toString());
                }
            });
        }
    }

    /** Carga el contenido si el gimnasio todavía no publicó su página. Devuelve true si cargó algo. */
    boolean cargar(GimnasioActual gimnasio, Perfil perfil) throws Exception {
        boolean yaTiene = ContextoGimnasio.ejecutarPara(gimnasio, () -> paginas.publicada().publicada());
        if (yaTiene) {
            return false;
        }
        Map<String, String> fotos = ContextoGimnasio.ejecutarPara(gimnasio, () -> subirFotos(perfil));
        // Las fotos se procesan en segundo plano; acá se procesan ya, porque la página solo acepta fotos listas.
        procesador.procesarGimnasio(gimnasio.id());
        // El procesamiento en segundo plano pudo haber "reclamado" alguna antes que nosotros: se espera a que termine.
        // (Sin esto, a veces la página fallaba con "la foto no terminó de procesarse": una carrera entre hilos.)
        esperarFotosListas(gimnasio, fotos.values());
        ContextoGimnasio.ejecutarPara(gimnasio, () -> {
            paginas.guardarTema(new Tema(fotos.get("logo"), perfil.colorPrincipal(), perfil.colorSecundario(), perfil.modo()),
                    ACTOR);
            paginas.guardarBorrador(new Contenido(bloques(perfil, fotos)), ACTOR);
            paginas.publicar(ACTOR);
            cargarAlumnos(perfil);
            cargarSolicitudes(perfil);
            return null;
        });
        return true;
    }

    private Map<String, String> subirFotos(Perfil perfil) throws Exception {
        Map<String, String> ids = new LinkedHashMap<>();
        ids.put("logo", subir(perfil.logo()));
        for (String nombre : List.of("sala", "funcional", "spinning", "yoga", "pesas", "cardio")) {
            ids.put(nombre, subir(nombre + ".jpg"));
        }
        return ids;
    }

    private String subir(String archivo) throws Exception {
        try (InputStream entrada = new ClassPathResource("demo/fotos/" + archivo).getInputStream()) {
            return media.subir(entrada.readAllBytes(), true, null, ACTOR);
        } catch (IOException e) {
            throw new IllegalStateException("Falta la ilustración de ejemplo " + archivo, e);
        }
    }

    private static List<Bloque> bloques(Perfil p, Map<String, String> f) {
        return List.of(
                new Bloque.Portada(true, p.titulo(), p.frase(), "Inscribite", p.fotosPortada().stream().map(f::get).toList()),
                new Bloque.QuienesSomos(true, "Quiénes somos", p.quienesSomos(), f.get(p.fotosPortada().get(1))),
                new Bloque.Actividades(true, "Actividades", p.actividades().stream()
                        .map(a -> new Bloque.Actividades.Actividad(a.nombre(), a.descripcion(), f.get(a.foto())))
                        .toList()),
                new Bloque.Horarios(true, "Horarios", p.horarios()),
                new Bloque.Planes(true, "Planes", p.planes()),
                new Bloque.Profesores(true, "Nuestro equipo", p.profesores()),
                new Bloque.Galeria(true, "Galería", List.of(f.get("sala"), f.get("funcional"), f.get("spinning"),
                        f.get("yoga"), f.get("pesas"), f.get("cardio"))),
                new Bloque.Contacto(true, "Contacto", p.direccion(), p.whatsapp(), p.instagram(),
                        "Atención en recepción de lunes a sábado"));
    }

    /** Alumnos inscriptos en el mostrador, con la ficha pendiente (algunos sin correo). */
    private void cargarAlumnos(Perfil p) {
        List<DatosMostrador> alumnos = List.of(
                new DatosMostrador("Lucía", "Fernández", "lucia@" + p.slug() + ".demo", "1155551001", LocalDate.of(1994, 3, 12)),
                new DatosMostrador("Diego", "Martínez", "diego@" + p.slug() + ".demo", "1155551002", LocalDate.of(1988, 11, 2)),
                new DatosMostrador("Rosa", "Benítez", null, "1155551003", LocalDate.of(1956, 7, 25)),
                new DatosMostrador("Tomás", "Acosta", "tomas@" + p.slug() + ".demo", "1155551004", LocalDate.now().minusYears(15)));
        for (DatosMostrador alumno : alumnos) {
            try {
                inscripciones.inscribirEnMostrador(alumno, p.admin(), p.urlBase());
            } catch (CorreoYaRegistrado yaEstaba) {
                // ya estaba inscripto: se sigue con el siguiente
            }
        }
    }

    /** Solicitudes de la web ya confirmadas, esperando en la bandeja de la recepción. */
    private void cargarSolicitudes(Perfil p) {
        solicitudes.cargarConfirmada(new DatosMostrador("Camila", "Herrera", "camila@" + p.slug() + ".demo", "1155552001",
                LocalDate.of(1999, 5, 30)));
        solicitudes.cargarConfirmada(new DatosMostrador("Joaquín", "Suárez", "joaquin@" + p.slug() + ".demo", "1155552002",
                LocalDate.of(2001, 9, 14)));
    }

    private void esperarFotosListas(GimnasioActual gimnasio, java.util.Collection<String> fotos) throws Exception {
        long limite = System.nanoTime() + java.time.Duration.ofSeconds(60).toNanos();
        while (true) {
            boolean listas = ContextoGimnasio.ejecutarPara(gimnasio,
                    () -> fotos.stream().allMatch(media::esPublicaYLista));
            if (listas || System.nanoTime() > limite) {
                return;
            }
            procesador.procesarGimnasio(gimnasio.id());
            Thread.sleep(200);
        }
    }
}
