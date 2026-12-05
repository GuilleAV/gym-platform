package com.gimnasio.plataforma;

import java.util.List;

import org.springframework.stereotype.Component;

import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;

/**
 * La puerta de entrada pública del módulo plataforma para dar de alta un gimnasio (UC-01).
 *
 * <p><b>Por qué una clase aparte:</b> el aprovisionamiento (crear la base, el usuario MySQL, correr las
 * migraciones) es un detalle interno del módulo. Los otros módulos, como el panel, solo necesitan "dar de alta un
 * gimnasio con este nombre y este dominio". Spring Modulith verifica que nadie de afuera use las clases internas:
 * esta es la que pueden usar.</p>
 */
@Component
public class AltaDeGimnasios {

    private final ServicioAprovisionamiento aprovisionamiento;
    private final Gimnasios gimnasios;

    AltaDeGimnasios(ServicioAprovisionamiento aprovisionamiento, Gimnasios gimnasios) {
        this.aprovisionamiento = aprovisionamiento;
        this.gimnasios = gimnasios;
    }

    /**
     * Crea el gimnasio con su base, sus migraciones y su dominio, y lo deja ACTIVO.
     *
     * @throws IllegalArgumentException si el slug o el dominio no son válidos, o el dominio es de otro gimnasio
     */
    public GimnasioActual darDeAlta(String slug, String nombre, String dominio) {
        ResultadoAlta alta = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(dominio)));
        return gimnasios.activoPorSlug(slug)
                .orElseThrow(() -> new IllegalStateException("El gimnasio " + alta.gimnasioId() + " no quedó activo"));
    }

    /**
     * Lleva todas las bases de gimnasio a la última versión del esquema (paso de cada actualización).
     *
     * @return cuántos gimnasios fallaron (0 = todos al día)
     */
    public long migrarTodos() {
        return aprovisionamiento.migrarTodos().stream().filter(r -> !r.ok()).count();
    }
}
