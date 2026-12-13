package com.gimnasio.plataforma.aprovisionamiento;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento.ResultadoMigracion;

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
    private volatile List<ResultadoMigracion> resultados = List.of();

    MigracionAlIniciar(ServicioAprovisionamiento aprovisionamiento) {
        this.aprovisionamiento = aprovisionamiento;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        resultados = aprovisionamiento.migrarTodos();
    }

    /**
     * Las bases que quedaron al día en este arranque (id → versión). Las usa el alta del perfil demo para no
     * migrarlas otra vez (BUG-011). Las que fallaron no están: esas se vuelven a intentar.
     */
    Map<Long, String> basesAlDia() {
        return resultados.stream().filter(r -> r.ok() && r.versionEsquema() != null)
                .collect(Collectors.toUnmodifiableMap(ResultadoMigracion::gimnasioId, ResultadoMigracion::versionEsquema));
    }
}
