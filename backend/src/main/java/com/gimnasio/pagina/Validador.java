package com.gimnasio.pagina;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Junta los errores de validación con el formato del resto de la API: {@code "campo: motivo"}, por ejemplo
 * {@code "bloques[2].items[0].nombre: obligatorio"}.
 *
 * <p>Los campos de la página son texto plano: se controla el largo y que no haya caracteres de control. No hace falta
 * "limpiar" HTML porque Angular siempre muestra el texto escapado (un {@code <script>} se ve como texto, no se
 * ejecuta).</p>
 */
final class Validador {

    private static final Pattern UUID = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    /** Caracteres de control invisibles (menos el salto de línea y el tabulador, que sí sirven en un texto largo). */
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n\\t\\r]]");

    private final String prefijo;
    private final List<String> errores;

    Validador(String prefijo) {
        this(prefijo, new ArrayList<>());
    }

    private Validador(String prefijo, List<String> errores) {
        this.prefijo = prefijo;
        this.errores = errores;
    }

    /** Un validador para una parte (por ejemplo, {@code items[2]}), que suma los errores al mismo lugar. */
    Validador parte(String sub) {
        return new Validador(prefijo + "." + sub, errores);
    }

    /** Para índices: {@code bloques.[0]} queda {@code bloques[0]}. */
    Validador parteSinPunto() {
        return new Validador(prefijo.replace(".[", "["), errores);
    }

    void texto(String campo, String valor, int maximo, boolean obligatorio) {
        if (valor == null || valor.isBlank()) {
            if (obligatorio) {
                agregar(campo, "obligatorio");
            }
            return;
        }
        if (valor.strip().length() > maximo) {
            agregar(campo, "hasta " + maximo + " caracteres");
        }
        if (CONTROL.matcher(valor).find()) {
            agregar(campo, "tiene caracteres no permitidos");
        }
    }

    void cantidad(String campo, List<?> lista, int minimo, int maximo) {
        int n = lista == null ? 0 : lista.size();
        if (n < minimo || n > maximo) {
            agregar(campo, minimo == 0 ? "hasta " + maximo : "entre " + minimo + " y " + maximo);
        }
    }

    /** Solo el formato del id: que la foto exista, sea de este gimnasio, esté lista y sea pública lo ve el servicio. */
    void foto(String campo, String uuid, boolean obligatoria) {
        if (uuid == null || uuid.isBlank()) {
            if (obligatoria) {
                agregar(campo, "elegí una foto");
            }
            return;
        }
        if (!UUID.matcher(uuid).matches()) {
            agregar(campo, "foto inválida");
        }
    }

    void patron(String campo, String valor, Pattern patron, String motivo) {
        if (valor != null && !valor.isBlank() && !patron.matcher(valor.strip()).matches()) {
            agregar(campo, motivo);
        }
    }

    void agregar(String campo, String motivo) {
        errores.add(prefijo + (campo.isEmpty() ? "" : "." + campo) + ": " + motivo);
    }

    List<String> errores() {
        return List.copyOf(errores);
    }
}
