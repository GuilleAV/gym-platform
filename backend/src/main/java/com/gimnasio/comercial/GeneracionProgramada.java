package com.gimnasio.comercial;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.Gimnasios;

/**
 * El job de las cuotas (ADR-0018 §3): todas las madrugadas recorre los gimnasios activos y genera las cuotas que
 * falten. Corre todos los días (no solo el 1) para recuperarse si el servidor estuvo apagado.
 *
 * <p>Cada gimnasio corre con SU contexto ({@link ContextoGimnasio#ejecutarPara}), que se limpia solo al terminar: un
 * gimnasio nunca escribe en la base de otro. Si uno falla, sigue con los demás.</p>
 */
@Component
class GeneracionProgramada {

    private static final Logger LOG = LoggerFactory.getLogger(GeneracionProgramada.class);

    private final Gimnasios gimnasios;
    private final Cuotas cuotas;

    GeneracionProgramada(Gimnasios gimnasios, Cuotas cuotas) {
        this.gimnasios = gimnasios;
        this.cuotas = cuotas;
    }

    /** A las 3:30 (UTC del servidor; cada gimnasio decide "qué día es hoy" con su propia zona horaria). */
    @Scheduled(cron = "${gym.cuotas.cron:0 30 3 * * *}")
    void generar() {
        for (long id : gimnasios.idsActivos()) {
            gimnasios.activoPorId(id).ifPresent(g -> {
                try {
                    int creadas = ContextoGimnasio.ejecutarPara(g, cuotas::generarDelMes);
                    if (creadas > 0) {
                        LOG.info("Gimnasio {}: {} cuotas nuevas", id, creadas);
                    }
                } catch (Exception e) {
                    LOG.warn("No se pudieron generar las cuotas del gimnasio {}: {}", id, e.getClass().getSimpleName());
                }
            });
        }
    }
}
