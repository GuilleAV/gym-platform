package com.gimnasio.multimedia;

import java.util.Optional;

/**
 * "¿Esta foto se está usando en algún lado?" Lo implementan los módulos que usan fotos (por ejemplo, la página
 * pública). Antes de borrar una foto, el módulo de fotos les pregunta a todos.
 *
 * <p><b>Por qué una interfaz acá y no una llamada directa:</b> la página usa al módulo de fotos, y si el módulo de fotos
 * también llamara a la página, quedarían enredados (dependencia circular). Con esta interfaz, el módulo de fotos no sabe
 * quién la implementa: Spring le pasa todas las implementaciones.</p>
 */
public interface UsoDeMedia {

    /** Dónde se usa la foto en el gimnasio actual ("la página: Galería"), o vacío si no se usa. */
    Optional<String> dondeSeUsa(String uuid);
}
