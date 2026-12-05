package com.gimnasio.operaciones;

import java.io.Console;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.gimnasio.identidad.ServicioSuperadmins;
import com.gimnasio.plataforma.AltaDeGimnasios;
import com.gimnasio.plataforma.ContextoPanel;

/**
 * Tareas que se corren desde la consola del servidor y terminan (ADR-0011). Se eligen con {@code GYM_TAREA}:
 *
 * <ul>
 *   <li>{@code migrar}: el catálogo (lo hace Flyway al arrancar, con {@code GYM_MIGRAR_AL_INICIAR=true}) y después
 *       TODAS las bases de gimnasio. Es el paso de cada actualización, justo después del backup.</li>
 *   <li>{@code crear-superadmin}: tu cuenta en una instalación nueva, sin pasar por la web. Correo y nombre por
 *       {@code GYM_TAREA_EMAIL} y {@code GYM_TAREA_NOMBRE}; la contraseña se escribe en la consola (no queda en el
 *       historial ni en la lista de procesos) o, para automatizar, por {@code GYM_TAREA_CLAVE}.</li>
 * </ul>
 *
 * <p>Corre primero que todo ({@code @Order(1)}) y sale con código 0 (bien) o 1 (falló), como cualquier comando: así
 * un script de despliegue sabe si seguir.</p>
 */
@Component
@Order(1)
class TareasDeConsola implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(TareasDeConsola.class);

    private final Environment entorno;
    private final ApplicationContext contexto;
    private final AltaDeGimnasios gimnasios;
    private final ServicioSuperadmins superadmins;

    TareasDeConsola(Environment entorno, ApplicationContext contexto, AltaDeGimnasios gimnasios,
            ServicioSuperadmins superadmins) {
        this.entorno = entorno;
        this.contexto = contexto;
        this.gimnasios = gimnasios;
        this.superadmins = superadmins;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        String tarea = entorno.getProperty("gym.tarea", "");
        if (tarea.isBlank()) {
            return; // arranque normal de la web
        }
        int codigo = ejecutar(tarea.strip());
        System.exit(SpringApplication.exit(contexto, () -> codigo));
    }

    /** Hace la tarea y devuelve el código de salida. Separado de {@link #run} para poder probarlo sin salir. */
    int ejecutar(String tarea) {
        return switch (tarea) {
            case "migrar" -> migrar();
            case "crear-superadmin" -> crearSuperadmin();
            default -> {
                LOG.error("Tarea desconocida: '{}'. Las que existen: migrar, crear-superadmin", tarea);
                yield 1;
            }
        };
    }

    private int migrar() {
        long fallidos = gimnasios.migrarTodos();
        if (fallidos > 0) {
            LOG.error("{} gimnasio(s) no se pudieron migrar: revisá el log de arriba y volvé a correr la tarea", fallidos);
            return 1;
        }
        LOG.info("Todas las bases están al día");
        return 0;
    }

    private int crearSuperadmin() {
        String email = entorno.getProperty("gym.tarea-email", "").strip();
        String nombre = entorno.getProperty("gym.tarea-nombre", "Superadmin").strip();
        if (email.isEmpty()) {
            LOG.error("Falta el correo: GYM_TAREA_EMAIL=tu@correo.com");
            return 1;
        }
        Optional<String> clave = Optional.ofNullable(entorno.getProperty("gym.tarea-clave")).filter(c -> !c.isBlank())
                .or(TareasDeConsola::leerClaveDeLaConsola);
        if (clave.isEmpty()) {
            LOG.error("Falta la contraseña: corré la tarea en una terminal (docker compose run) o con GYM_TAREA_CLAVE");
            return 1;
        }
        try {
            ContextoPanel.ejecutarEnPanel(() -> {
                superadmins.crearSiNoExiste(email, nombre, clave.get());
                return null;
            });
        } catch (IllegalArgumentException e) {
            LOG.error("No se creó: {}", e.getMessage());
            return 1;
        } catch (Exception e) {
            LOG.error("No se creó el superadmin: {}", e.getClass().getSimpleName());
            return 1;
        }
        // crearSiNoExiste no pisa una cuenta existente: si ya estaba, la contraseña NO cambia.
        LOG.info("Superadmin {} listo (si ya existía, no se cambió nada)", email);
        return 0;
    }

    /** Pide la contraseña sin mostrarla (como sudo). Vacío si no hay terminal. */
    private static Optional<String> leerClaveDeLaConsola() {
        Console consola = System.console();
        if (consola == null) {
            return Optional.empty();
        }
        char[] primera = consola.readPassword("Contraseña del superadmin: ");
        char[] segunda = consola.readPassword("Repetila: ");
        if (primera == null || segunda == null || !java.util.Arrays.equals(primera, segunda)) {
            consola.printf("No coinciden.%n");
            return Optional.empty();
        }
        return Optional.of(new String(primera));
    }
}
