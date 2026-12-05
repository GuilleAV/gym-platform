package com.gimnasio.plataforma.aprovisionamiento;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * En desarrollo, al arrancar, pone al día las bases de TODOS los gimnasios (no solo las del perfil demo).
 *
 * <p>En producción está apagado ({@code GYM_MIGRAR_AL_INICIAR=false}): las migraciones son un paso aparte del
 * despliegue ({@code --gym.tarea=migrar}, ADR-0011), para que un error de migración no deje la web a medio arrancar
 * y para poder hacer un backup justo antes.</p>
 */
@Component
@Order(5) // antes que el alta del perfil demo (10) y que los usuarios de ejemplo
@ConditionalOnProperty(name = "gym.migraciones.gimnasios-al-iniciar", havingValue = "true")
class MigracionAlIniciar implements ApplicationRunner {

    private final ServicioAprovisionamiento aprovisionamiento;

    MigracionAlIniciar(ServicioAprovisionamiento aprovisionamiento) {
        this.aprovisionamiento = aprovisionamiento;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        aprovisionamiento.migrarTodos();
    }
}
