package com.gimnasio.pagina;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** El contenido de la página: los bloques, en el orden en que se muestran (ADR-0009). */
@JsonIgnoreProperties(ignoreUnknown = true) // un campo de más se descarta: nunca llega a la base
public record Contenido(List<Bloque> bloques) {

    /** Tope de bloques: alcanza y sobra para una página, y evita contenidos enormes. */
    public static final int MAXIMO_DE_BLOQUES = 20;

    public Contenido {
        bloques = bloques == null ? List.of() : bloques.stream().filter(b -> b != null).toList();
    }

    /** Errores de forma ("bloques[1].titulo: obligatorio"). Que las fotos existan lo controla el servicio. */
    public List<String> errores() {
        Validador v = new Validador("bloques");
        if (bloques.size() > MAXIMO_DE_BLOQUES) {
            v.agregar("", "hasta " + MAXIMO_DE_BLOQUES + " bloques");
        }
        Set<Class<?>> tipos = new HashSet<>();
        for (int i = 0; i < bloques.size(); i++) {
            Bloque bloque = bloques.get(i);
            Validador delBloque = v.parte("[" + i + "]").parteSinPunto();
            if (!tipos.add(bloque.getClass())) {
                delBloque.agregar("", "ya hay un bloque " + bloque.etiqueta() + " (uno de cada tipo)");
            }
            bloque.validar(delBloque);
        }
        return v.errores();
    }

    /** Todas las fotos que usa la página, sin repetir. */
    public Set<String> fotos() {
        Set<String> fotos = new HashSet<>();
        bloques.forEach(b -> fotos.addAll(b.fotosUsadas()));
        return fotos;
    }

    /** Solo los bloques prendidos: lo que ve el público. */
    public Contenido soloVisibles() {
        return new Contenido(bloques.stream().filter(Bloque::visible).toList());
    }
}
