package com.gimnasio.comercial;

import java.util.Optional;

import org.springframework.stereotype.Service;

/**
 * ACC-04: ¿se frena la entrada de un alumno por deuda? Configurable por gimnasio (apagado por defecto): si está
 * prendido, frena a quien debe una cuota vencida hace más de la tolerancia. Lo usan el kiosco (frena) y la entrada
 * manual de la recepción (solo avisa: la recepción puede hacer una excepción).
 */
@Service
public class ReglaDeAcceso {

    public static final String MENSAJE = "Tenés una cuota vencida. Pasá por recepción.";

    private final ConfiguracionCobros configuracion;
    private final CuentaCorriente cuentas;

    public ReglaDeAcceso(ConfiguracionCobros configuracion, CuentaCorriente cuentas) {
        this.configuracion = configuracion;
        this.cuentas = cuentas;
    }

    /** El motivo para frenarlo, o vacío si puede entrar. */
    public Optional<String> motivoDeBloqueo(long alumnoId) {
        ConfiguracionCobros.Parametros p = configuracion.parametros();
        if (!p.bloquearPorDeuda()) {
            return Optional.empty();
        }
        return cuentas.debeVencida(alumnoId, p.diasTolerancia()) ? Optional.of(MENSAJE) : Optional.empty();
    }

    /** Para avisarle a la recepción aunque el bloqueo esté apagado. */
    public boolean debeVencida(long alumnoId) {
        return cuentas.debeVencida(alumnoId, configuracion.parametros().diasTolerancia());
    }
}
