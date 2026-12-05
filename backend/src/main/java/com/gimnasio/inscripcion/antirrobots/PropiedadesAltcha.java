package com.gimnasio.inscripcion.antirrobots;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración del desafío antirrobots ALTCHA (ADR-0010).
 *
 * @param clave    secreto para firmar los desafíos (HMAC-SHA256). Vacío = se genera uno al arrancar
 * @param prefijo  dificultad: dígitos hexadecimales con los que tiene que empezar el hash ("0000" ≈ 65.000 intentos)
 * @param vigencia cuánto vale un desafío sin usar
 */
@ConfigurationProperties("gym.altcha")
public record PropiedadesAltcha(String clave, String prefijo, Duration vigencia) {
}
