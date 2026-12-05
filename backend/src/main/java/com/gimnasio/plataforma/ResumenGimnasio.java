package com.gimnasio.plataforma;

import java.util.List;

/** Un gimnasio tal como lo ve el panel de la plataforma: sin datos de su base, solo los del catálogo. */
public record ResumenGimnasio(long id, String slug, String nombre, String estado, List<String> dominios) {

    public ResumenGimnasio {
        dominios = List.copyOf(dominios);
    }
}
