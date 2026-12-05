package com.gimnasio.entrenamiento;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Un ejercicio propio del gimnasio, tal como lo carga el profesor o el administrador (ADR-0012). */
public record DatosEjercicio(String nombre, String descripcion, String equipo, String medida, List<String> principales,
        List<String> secundarios, String videoUrl) {

    public static final Set<String> EQUIPOS = Set.of("BARRA", "MANCUERNAS", "MAQUINA", "POLEA", "PESO_CORPORAL",
            "KETTLEBELL", "BANDA", "CARDIO", "OTRO");
    public static final Set<String> MEDIDAS = Set.of("REPETICIONES", "TIEMPO");

    public DatosEjercicio {
        nombre = limpio(nombre);
        descripcion = limpio(descripcion);
        principales = principales == null ? List.of() : principales.stream().filter(m -> m != null && !m.isBlank()).distinct().toList();
        secundarios = secundarios == null ? List.of() : secundarios.stream().filter(m -> m != null && !m.isBlank()).distinct().toList();
    }

    /** Errores de validación ("campo: motivo"), contra la lista de músculos que existen. Vacía si está todo bien. */
    public List<String> errores(Set<String> musculosValidos) {
        List<String> errores = new ArrayList<>();
        if (nombre == null || nombre.length() > 80) {
            errores.add("nombre: obligatorio, hasta 80 caracteres");
        }
        if (descripcion != null && descripcion.length() > 500) {
            errores.add("descripcion: hasta 500 caracteres");
        }
        if (equipo == null || !EQUIPOS.contains(equipo)) {
            errores.add("equipo: elegí uno de la lista");
        }
        if (medida == null || !MEDIDAS.contains(medida)) {
            errores.add("medida: REPETICIONES o TIEMPO");
        }
        if (principales.isEmpty()) {
            errores.add("principales: elegí al menos un músculo principal");
        }
        Set<String> todos = new HashSet<>(principales);
        todos.addAll(secundarios);
        if (!musculosValidos.containsAll(todos)) {
            errores.add("musculos: hay un músculo que no existe");
        }
        if (secundarios.stream().anyMatch(principales::contains)) {
            errores.add("secundarios: un músculo no puede ser principal y secundario a la vez");
        }
        if (EnlaceDeVideo.validar(videoUrl).isEmpty()) {
            errores.add("videoUrl: solo enlaces https de YouTube o Vimeo");
        }
        return errores;
    }

    private static String limpio(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip().replaceAll("\\s+", " ");
    }
}
