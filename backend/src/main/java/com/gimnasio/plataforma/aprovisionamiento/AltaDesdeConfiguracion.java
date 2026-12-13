package com.gimnasio.plataforma.aprovisionamiento;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Al arrancar, da de alta los gimnasios listados en {@code gym.aprovisionamiento.gimnasios}.
 *
 * <p>En desarrollo se usa con el perfil {@code demo} (application-demo.yml), que lista dos gimnasios
 * de ejemplo. Como el alta es idempotente, reiniciar la app no duplica nada. Los gimnasios de ejemplo
 * están en configuración, no en el código: el código no sabe nada de "gym_001" ni de "gym_002".</p>
 */
@Component
@Order(10) // antes que otros arranques que necesitan los gimnasios ya creados
class AltaDesdeConfiguracion implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(AltaDesdeConfiguracion.class);

    private final ServicioAprovisionamiento servicio;
    private final PropiedadesAprovisionamiento propiedades;
    /** Solo existe si las migraciones corren al iniciar (desarrollo); ya corrió antes que este alta (orden 5 < 10). */
    private final ObjectProvider<MigracionAlIniciar> migracionAlIniciar;

    AltaDesdeConfiguracion(ServicioAprovisionamiento servicio, PropiedadesAprovisionamiento propiedades,
            ObjectProvider<MigracionAlIniciar> migracionAlIniciar) {
        this.servicio = servicio;
        this.propiedades = propiedades;
        this.migracionAlIniciar = migracionAlIniciar;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        // Las bases que la migración del arranque acaba de poner al día no se vuelven a migrar (BUG-011).
        MigracionAlIniciar migracion = migracionAlIniciar.getIfAvailable();
        Map<Long, String> alDia = migracion != null ? migracion.basesAlDia() : Map.of();
        for (AltaGimnasio alta : propiedades.gimnasios()) {
            ResultadoAlta resultado = servicio.darDeAlta(alta, alDia);
            LOG.info("Alta desde configuración: '{}' -> {} (esquema v{})",
                    alta.slug(), resultado.nombreBd(), resultado.versionEsquema());
        }
    }
}
