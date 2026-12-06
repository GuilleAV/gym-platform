package com.gimnasio.operaciones.demo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.gimnasio.entrenamiento.ContenidoRutina;
import com.gimnasio.entrenamiento.ContenidoRutina.DiaPlan;
import com.gimnasio.entrenamiento.ContenidoRutina.EjercicioPlan;
import com.gimnasio.entrenamiento.ContenidoRutina.SeriePlan;
import com.gimnasio.entrenamiento.Rutinas;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.PostulacionesProfesor;
import com.gimnasio.kiosco.PinesDeKiosco;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.profesores.DatosProfesor;
import com.gimnasio.profesores.FichasDeProfesor;

/**
 * El contenido de ejemplo de la Fase 1 (perfil demo): un profesor con su ficha, una alumna con app y su rutina
 * publicada, cuatro semanas de entrenamientos (para que el gráfico de progreso tenga algo que mostrar), PINs del
 * kiosco y una postulación de profesor en la bandeja.
 *
 * <p>Va aparte de {@link ContenidoDemo} a propósito: aquel no se vuelve a cargar si la página ya está publicada, y en
 * una base de demo que ya existía esto tiene que aparecer igual. Su propia regla de "una sola vez": si el gimnasio ya
 * tiene alguna rutina, no toca nada.</p>
 *
 * <p>Usa los servicios públicos de cada módulo, salvo dos cosas que ninguna pantalla hace y solo tienen sentido acá:
 * dar de alta alumnos ya ACTIVOS con su ficha completa y cargar entrenamientos con fechas pasadas. Eso va con SQL
 * directo.</p>
 */
@Component
@Order(60) // después de los usuarios de ejemplo (20) y del contenido de la página (50)
@ConditionalOnProperty(name = "gym.demo.contenido", havingValue = "true")
class EntrenamientoDemo implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(EntrenamientoDemo.class);
    private static final String ACTOR = "demo";
    static final String PIN_ALUMNA = "482915";
    static final String PIN_SIN_APP = "739164";
    static final String DNI_ALUMNA = "35111222";
    static final String DNI_SIN_APP = "20333444";

    private final Gimnasios gimnasios;
    private final BaseDelGimnasio base;
    private final ServicioUsuarios usuarios;
    private final FichasDeProfesor fichas;
    private final Rutinas rutinas;
    private final PinesDeKiosco pines;
    private final PostulacionesProfesor postulaciones;

    EntrenamientoDemo(Gimnasios gimnasios, BaseDelGimnasio base, ServicioUsuarios usuarios, FichasDeProfesor fichas,
            Rutinas rutinas, PinesDeKiosco pines, PostulacionesProfesor postulaciones) {
        this.gimnasios = gimnasios;
        this.base = base;
        this.usuarios = usuarios;
        this.fichas = fichas;
        this.rutinas = rutinas;
        this.pines = pines;
        this.postulaciones = postulaciones;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        for (ContenidoDemo.Perfil perfil : ContenidoDemo.PERFILES) {
            gimnasios.activoPorSlug(perfil.slug()).ifPresent(gimnasio -> {
                try {
                    if (cargar(gimnasio, perfil.slug())) {
                        LOG.info("Entrenamiento de ejemplo listo en {}", perfil.slug());
                    }
                } catch (Exception e) {
                    LOG.warn("No se pudo cargar el entrenamiento de ejemplo en {}: {}", perfil.slug(), e.toString());
                }
            });
        }
    }

    static String profesor(String slug) {
        return "profe@" + slug + ".localhost";
    }

    static String alumna(String slug) {
        return "alumno@" + slug + ".localhost";
    }

    /** @return true si cargó algo (false: ya tenía rutinas) */
    boolean cargar(GimnasioActual gimnasio, String slug) throws Exception {
        return ContextoGimnasio.ejecutarPara(gimnasio, () -> base.enTransaccion(() -> {
            if (base.jdbc().queryForObject("SELECT COUNT(*) FROM rutina", Integer.class) > 0) {
                return false;
            }
            usuarios.idDe(profesor(slug)).ifPresent(id -> {
                fichas.crearDesdePostulacion(id, new DatosProfesor("1155550101",
                        "Profesorado de Educación Física (ISEF). Curso de entrenamiento funcional.",
                        "Musculación, funcional", "Hace 8 años que entreno gente de todas las edades."));
                fichas.cambiarVisible(id, true, ACTOR);
            });

            long valentina = alumnoActivo("Valentina", "Sosa", DNI_ALUMNA, alumna(slug),
                    usuarios.idDe(alumna(slug)).orElse(null));
            pines.guardarPin(valentina, PIN_ALUMNA, ACTOR);
            pines.configurar(valentina, "Vale S.", true);
            long carlos = alumnoActivo("Carlos", "Díaz", DNI_SIN_APP, null, null);
            pines.guardarPin(carlos, PIN_SIN_APP, ACTOR);
            pines.configurar(carlos, "Carlos D.", false); // no aceptó aparecer en el tablero

            long rutina = rutinas.crear(valentina, "Fuerza 3 días", "Ganar fuerza", ACTOR).orElseThrow();
            rutinas.guardarBorrador(rutina, contenido(), ACTOR);
            rutinas.publicar(rutina, ACTOR);
            cargarHistorial(valentina, rutina);

            postulaciones.cargarConfirmada(new PostulacionesProfesor.Formulario("Julieta", "Ramos",
                    "julieta@" + slug + ".demo", "1155553001", "Licenciada en Educación Física. Instructora de pilates.",
                    "Funcional, pilates", "Doy clases hace 5 años y busco sumarme a un equipo."));
            return true;
        }));
    }

    private ContenidoRutina contenido() {
        return new ContenidoRutina(null, null, List.of(
                new DiaPlan("Día A · Piernas y empuje", List.of(
                        ejercicio("SENTADILLA_BARRA", 120, "Bajá hasta que la cadera pase la rodilla.", series(4, 8, "50")),
                        ejercicio("PRESS_BANCA_BARRA", 90, null, series(4, 8, "35")),
                        ejercicio("REMO_BARRA", 90, null, series(3, 10, "30")),
                        tiempo("PLANCHA", 60, 3, 45))),
                new DiaPlan("Día B · Espalda y hombros", List.of(
                        ejercicio("PESO_MUERTO", 150, "Espalda neutra todo el recorrido.", series(3, 6, "60")),
                        ejercicio("PRESS_MILITAR", 90, null, series(3, 8, "25")),
                        ejercicio("JALON_PECHO", 75, null, series(3, 10, "40")),
                        ejercicio("ESTOCADAS", 60, null, series(3, 12, "10")))),
                new DiaPlan("Día C · Completo", List.of(
                        ejercicio("PRENSA", 90, null, series(4, 10, "100")),
                        ejercicio("PRESS_BANCA_MANCUERNAS", 75, null, series(3, 10, "14")),
                        ejercicio("REMO_MANCUERNA", 60, null, series(3, 10, "16")),
                        tiempo("CINTA", 0, 1, 900)))));
    }

    /**
     * Cuatro semanas de entrenamientos (lunes, miércoles y viernes), con los kilos subiendo de a poco: lo que se ve
     * en "Mi progreso" y en lo que el profesor consulta.
     */
    private void cargarHistorial(long alumnoId, long rutinaId) {
        List<Map<String, Object>> dias = base.jdbc().queryForList("""
                SELECT d.id AS dia FROM rutina_dia d JOIN rutina_version v ON v.id = d.version_id
                WHERE v.rutina_id = ? AND v.estado = 'PUBLICADA' ORDER BY d.orden""", rutinaId);
        LocalDate hoy = LocalDate.now();
        LocalDate lunes = hoy.minusDays(hoy.getDayOfWeek().getValue() - 1L);
        for (int semana = 4; semana >= 1; semana--) {
            for (int d = 0; d < dias.size(); d++) {
                LocalDate fecha = lunes.minusWeeks(semana).plusDays(d * 2L);
                long diaId = ((Number) dias.get(d).get("dia")).longValue();
                base.jdbc().update("""
                        INSERT INTO sesion_entrenamiento (alumno_id, dia_id, fecha, estado, origen, version, iniciada_en, terminada_en)
                        VALUES (?, ?, ?, 'TERMINADA', ?, 1, ?, ?)""", alumnoId, diaId, fecha, d == 1 ? "KIOSCO" : "APP",
                        fecha.atTime(19, 0), fecha.atTime(20, 10));
                long sesion = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                // De lo indicado, cuánto levantaba esa semana: 2,5 kg menos por cada semana hacia atrás.
                base.jdbc().update("""
                        INSERT INTO serie_realizada (sesion_id, rutina_ejercicio_id, ejercicio_id, numero, repeticiones, segundos, peso)
                        SELECT ?, re.id, re.ejercicio_id, sp.numero, sp.repeticiones, sp.segundos,
                               CASE WHEN sp.peso_sugerido IS NULL THEN NULL ELSE GREATEST(sp.peso_sugerido - ?, 0) END
                        FROM rutina_ejercicio re JOIN serie_planificada sp ON sp.rutina_ejercicio_id = re.id
                        WHERE re.dia_id = ?""", sesion, new BigDecimal("2.5").multiply(BigDecimal.valueOf(semana - 1L)), diaId);
            }
        }
    }

    private long alumnoActivo(String nombre, String apellido, String dni, String email, Long usuarioId) {
        base.jdbc().update("""
                INSERT INTO alumno (nombre, apellido, email, celular, fecha_nacimiento, dni, direccion, emergencia_nombre,
                    emergencia_telefono, objetivo, usuario_id, estado)
                VALUES (?, ?, ?, '1155554000', '1996-04-18', ?, 'Av. Siempreviva 742', 'Marta Sosa', '1155554999', 'FUERZA', ?,
                    'ACTIVO')""", nombre, apellido, email, dni, usuarioId);
        return base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private EjercicioPlan ejercicio(String codigo, int descanso, String nota, List<SeriePlan> series) {
        return new EjercicioPlan(id(codigo), descanso, nota, null, series);
    }

    private EjercicioPlan tiempo(String codigo, int descanso, int cantidad, int segundos) {
        List<SeriePlan> series = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            series.add(new SeriePlan(null, segundos, null));
        }
        return new EjercicioPlan(id(codigo), descanso, null, null, series);
    }

    private static List<SeriePlan> series(int cantidad, int repeticiones, String peso) {
        List<SeriePlan> series = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            series.add(new SeriePlan(repeticiones, null, new BigDecimal(peso)));
        }
        return series;
    }

    private long id(String codigo) {
        return base.jdbc().queryForObject("SELECT id FROM ejercicio WHERE codigo = ?", Long.class, codigo);
    }
}
