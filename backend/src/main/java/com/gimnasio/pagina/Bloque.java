package com.gimnasio.pagina;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Un bloque de la página pública (ADR-0009 §2). El catálogo es cerrado: solo existen estos tipos, cada uno con sus
 * campos de texto y fotos. No hay HTML libre en ningún lado.
 *
 * <p>En el JSON, el campo {@code tipo} dice qué bloque es ({@code "PORTADA"}, {@code "GALERIA"}…). Un tipo que no está
 * en la lista se rechaza. Al guardar, el JSON se vuelve a armar desde estos records: un campo de más que mande alguien
 * se descarta y nunca llega a la base.</p>
 *
 * <p><b>Agregar un bloque nuevo</b> (el catálogo va a crecer): un record más acá, con su validación, sumarlo a
 * {@code @JsonSubTypes} y a {@code permits}, y su componente en Angular. Los demás bloques no se tocan.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true) // un campo de más se descarta: nunca llega a la base
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "tipo")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Bloque.Portada.class, name = "PORTADA"),
    @JsonSubTypes.Type(value = Bloque.QuienesSomos.class, name = "QUIENES_SOMOS"),
    @JsonSubTypes.Type(value = Bloque.Actividades.class, name = "ACTIVIDADES"),
    @JsonSubTypes.Type(value = Bloque.Horarios.class, name = "HORARIOS"),
    @JsonSubTypes.Type(value = Bloque.Planes.class, name = "PLANES"),
    @JsonSubTypes.Type(value = Bloque.Profesores.class, name = "PROFESORES"),
    @JsonSubTypes.Type(value = Bloque.Galeria.class, name = "GALERIA"),
    @JsonSubTypes.Type(value = Bloque.Contacto.class, name = "CONTACTO")
})
public sealed interface Bloque permits Bloque.Portada, Bloque.QuienesSomos, Bloque.Actividades, Bloque.Horarios,
        Bloque.Planes, Bloque.Profesores, Bloque.Galeria, Bloque.Contacto {

    /** Apagado = se guarda pero no se muestra en la página pública. */
    boolean visible();

    /**
     * Las fotos que usa el bloque (ids de la galería), para validarlas y para no dejar borrar una foto en uso.
     * (Sin "get" adelante a propósito: así Jackson no lo toma como un campo más del JSON.)
     */
    List<String> fotosUsadas();

    /** El nombre del bloque para mostrárselo a una persona ("la foto se usa en Galería"). */
    String etiqueta();

    void validar(Validador v);

    // ------------------------------------------------------------------------------------------------ bloques

    /**
     * Portada: título, frase, botón y hasta 5 fotos que pasan solas (ADR-0017).
     *
     * <p>Cómo pasan las fotos son opciones cerradas, no CSS: {@code movimiento} AUTOMATICO|MANUAL, {@code efecto}
     * FUNDIDO|DESLIZAR y {@code velocidad} LENTA|NORMAL|RAPIDA. Si no vienen (una página guardada antes de existir
     * estas opciones), valen AUTOMATICO, FUNDIDO y NORMAL. Como el contenido se guarda en JSON, no hace falta migrar.</p>
     */
    record Portada(boolean visible, String titulo, String frase, String textoBoton, List<String> fotos,
            String movimiento, String efecto, String velocidad) implements Bloque {

        static final List<String> MOVIMIENTOS = List.of("AUTOMATICO", "MANUAL");
        static final List<String> EFECTOS = List.of("FUNDIDO", "DESLIZAR");
        static final List<String> VELOCIDADES = List.of("LENTA", "NORMAL", "RAPIDA");

        @JsonCreator // con dos constructores, el JSON usa siempre el completo
        public Portada {
            titulo = limpio(titulo);
            frase = limpio(frase);
            textoBoton = limpio(textoBoton);
            fotos = lista(fotos);
            movimiento = opcion(movimiento, "AUTOMATICO");
            efecto = opcion(efecto, "FUNDIDO");
            velocidad = opcion(velocidad, "NORMAL");
        }

        /** Una portada con el carrusel por defecto (automático, fundido, velocidad normal). */
        public Portada(boolean visible, String titulo, String frase, String textoBoton, List<String> fotos) {
            this(visible, titulo, frase, textoBoton, fotos, null, null, null);
        }

        private static String opcion(String valor, String porDefecto) {
            return valor == null || valor.isBlank() ? porDefecto : valor.strip().toUpperCase(java.util.Locale.ROOT);
        }

        @Override
        public List<String> fotosUsadas() {
            return fotos;
        }

        @Override
        public String etiqueta() {
            return "Portada";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, true);
            v.texto("frase", frase, 160, false);
            v.texto("textoBoton", textoBoton, 30, false);
            v.cantidad("fotos", fotos, 0, 5);
            for (int i = 0; i < fotos.size(); i++) {
                v.foto("fotos[" + i + "]", fotos.get(i), true);
            }
            if (!MOVIMIENTOS.contains(movimiento)) {
                v.agregar("movimiento", "AUTOMATICO o MANUAL");
            }
            if (!EFECTOS.contains(efecto)) {
                v.agregar("efecto", "FUNDIDO o DESLIZAR");
            }
            if (!VELOCIDADES.contains(velocidad)) {
                v.agregar("velocidad", "LENTA, NORMAL o RAPIDA");
            }
        }
    }

    record QuienesSomos(boolean visible, String titulo, String texto, String foto) implements Bloque {
        public QuienesSomos {
            titulo = limpio(titulo);
            texto = limpio(texto);
            foto = limpio(foto);
        }

        @Override
        public List<String> fotosUsadas() {
            return foto == null ? List.of() : List.of(foto);
        }

        @Override
        public String etiqueta() {
            return "Quiénes somos";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.texto("texto", texto, 2000, true);
            v.foto("foto", foto, false);
        }
    }

    record Actividades(boolean visible, String titulo, List<Actividad> items) implements Bloque {
        public Actividades {
            titulo = limpio(titulo);
            items = lista(items);
        }

        public record Actividad(String nombre, String descripcion, String foto) {
            public Actividad {
                nombre = limpio(nombre);
                descripcion = limpio(descripcion);
                foto = limpio(foto);
            }
        }

        @Override
        public List<String> fotosUsadas() {
            return items.stream().map(Actividad::foto).filter(f -> f != null).toList();
        }

        @Override
        public String etiqueta() {
            return "Actividades";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.cantidad("items", items, 1, 12);
            for (int i = 0; i < items.size(); i++) {
                Validador item = v.parte("items[" + i + "]");
                item.texto("nombre", items.get(i).nombre(), 80, true);
                item.texto("descripcion", items.get(i).descripcion(), 300, false);
                item.foto("foto", items.get(i).foto(), false);
            }
        }
    }

    record Horarios(boolean visible, String titulo, List<Franja> filas) implements Bloque {
        public Horarios {
            titulo = limpio(titulo);
            filas = lista(filas);
        }

        /** Por ejemplo: dias "Lunes a viernes", horario "7 a 23 h". */
        public record Franja(String dias, String horario) {
            public Franja {
                dias = limpio(dias);
                horario = limpio(horario);
            }
        }

        @Override
        public List<String> fotosUsadas() {
            return List.of();
        }

        @Override
        public String etiqueta() {
            return "Horarios";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.cantidad("filas", filas, 1, 20);
            for (int i = 0; i < filas.size(); i++) {
                Validador fila = v.parte("filas[" + i + "]");
                fila.texto("dias", filas.get(i).dias(), 40, true);
                fila.texto("horario", filas.get(i).horario(), 60, true);
            }
        }
    }

    record Planes(boolean visible, String titulo, List<Plan> items) implements Bloque {
        public Planes {
            titulo = limpio(titulo);
            items = lista(items);
        }

        /** El precio es texto ("$25.000 por mes"): se carga a mano hasta que exista el módulo comercial. */
        public record Plan(String nombre, String precio, String incluye) {
            public Plan {
                nombre = limpio(nombre);
                precio = limpio(precio);
                incluye = limpio(incluye);
            }
        }

        @Override
        public List<String> fotosUsadas() {
            return List.of();
        }

        @Override
        public String etiqueta() {
            return "Planes y precios";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.cantidad("items", items, 1, 8);
            for (int i = 0; i < items.size(); i++) {
                Validador plan = v.parte("items[" + i + "]");
                plan.texto("nombre", items.get(i).nombre(), 80, true);
                plan.texto("precio", items.get(i).precio(), 40, true);
                plan.texto("incluye", items.get(i).incluye(), 300, false);
            }
        }
    }

    record Profesores(boolean visible, String titulo, List<Profesor> items) implements Bloque {
        public Profesores {
            titulo = limpio(titulo);
            items = lista(items);
        }

        public record Profesor(String nombre, String especialidad, String foto) {
            public Profesor {
                nombre = limpio(nombre);
                especialidad = limpio(especialidad);
                foto = limpio(foto);
            }
        }

        @Override
        public List<String> fotosUsadas() {
            return items.stream().map(Profesor::foto).filter(f -> f != null).toList();
        }

        @Override
        public String etiqueta() {
            return "Profesores";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.cantidad("items", items, 1, 20);
            for (int i = 0; i < items.size(); i++) {
                Validador profe = v.parte("items[" + i + "]");
                profe.texto("nombre", items.get(i).nombre(), 80, true);
                profe.texto("especialidad", items.get(i).especialidad(), 80, false);
                profe.foto("foto", items.get(i).foto(), false);
            }
        }
    }

    record Galeria(boolean visible, String titulo, List<String> fotos) implements Bloque {
        public Galeria {
            titulo = limpio(titulo);
            fotos = lista(fotos);
        }

        @Override
        public List<String> fotosUsadas() {
            return fotos;
        }

        @Override
        public String etiqueta() {
            return "Galería";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.cantidad("fotos", fotos, 1, 30);
            for (int i = 0; i < fotos.size(); i++) {
                v.foto("fotos[" + i + "]", fotos.get(i), true);
            }
        }
    }

    /**
     * Contacto. No hay campos de URL libres: el mapa se arma con la dirección y los enlaces de WhatsApp e Instagram,
     * con el número y el usuario. Así nadie puede poner un enlace a un sitio malicioso en la página.
     */
    record Contacto(boolean visible, String titulo, String direccion, String whatsapp, String instagram,
            String horarioAtencion) implements Bloque {

        private static final Pattern WHATSAPP = Pattern.compile("^\\+?[0-9]{8,15}$");
        private static final Pattern INSTAGRAM = Pattern.compile("^[A-Za-z0-9._]{1,30}$");

        public Contacto {
            titulo = limpio(titulo);
            direccion = limpio(direccion);
            whatsapp = limpio(whatsapp) == null ? null : limpio(whatsapp).replaceAll("[\\s-]", "");
            instagram = limpio(instagram) == null ? null : limpio(instagram).replaceFirst("^@", "");
            horarioAtencion = limpio(horarioAtencion);
        }

        @Override
        public List<String> fotosUsadas() {
            return List.of();
        }

        @Override
        public String etiqueta() {
            return "Contacto";
        }

        @Override
        public void validar(Validador v) {
            v.texto("titulo", titulo, 80, false);
            v.texto("direccion", direccion, 200, false);
            v.patron("whatsapp", whatsapp, WHATSAPP, "solo números, con el código de país (ej. 5491155551234)");
            v.patron("instagram", instagram, INSTAGRAM, "el usuario de Instagram, sin @ ni enlaces");
            v.texto("horarioAtencion", horarioAtencion, 200, false);
            if (Stream.of(direccion, whatsapp, instagram, horarioAtencion).allMatch(c -> c == null || c.isBlank())) {
                v.agregar("", "completá al menos un dato de contacto");
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ ayuda

    /** Sin espacios de más; vacío cuenta como "no lo completó". */
    private static String limpio(String valor) {
        if (valor == null) {
            return null;
        }
        String recortado = valor.strip();
        return recortado.isEmpty() ? null : recortado;
    }

    private static <T> List<T> lista(List<T> valores) {
        return valores == null ? List.of() : List.copyOf(new ArrayList<>(valores).stream().filter(v -> v != null).toList());
    }
}
