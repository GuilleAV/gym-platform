package com.gimnasio.entrenamiento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lo que el profesor escribe en el borrador de una rutina (ADR-0012 §3): días, ejercicios y series planificadas.
 * Se valida entero antes de guardar, y los errores dicen dónde están ("dias[1].ejercicios[0].series[2]…") para que la
 * pantalla los ponga en su lugar.
 */
public record ContenidoRutina(LocalDate vigenteDesde, LocalDate vigenteHasta, List<DiaPlan> dias) {

    public static final int MAXIMO_DIAS = 7;
    public static final int MAXIMO_EJERCICIOS_POR_DIA = 20;
    public static final int MAXIMO_SERIES = 10;
    private static final BigDecimal PESO_MAXIMO = new BigDecimal("999.99");

    public record DiaPlan(String nombre, List<EjercicioPlan> ejercicios) {
        public DiaPlan {
            nombre = nombre == null || nombre.isBlank() ? null : nombre.strip();
            ejercicios = ejercicios == null ? List.of() : ejercicios;
        }
    }

    public record EjercicioPlan(Long ejercicioId, Integer descansoSeg, String nota, String videoUrl, List<SeriePlan> series) {
        public EjercicioPlan {
            nota = nota == null || nota.isBlank() ? null : nota.strip();
            series = series == null ? List.of() : series;
        }
    }

    public record SeriePlan(Integer repeticiones, Integer segundos, BigDecimal pesoSugerido) {
    }

    public ContenidoRutina {
        dias = dias == null ? List.of() : dias;
    }

    /**
     * Errores de validación ("ruta: motivo"). Vacía si está todo bien.
     *
     * @param medidas la medida (REPETICIONES o TIEMPO) de cada ejercicio del catálogo que existe, por id
     */
    public List<String> errores(Map<Long, String> medidas) {
        List<String> errores = new ArrayList<>();
        if (vigenteDesde != null && vigenteHasta != null && vigenteHasta.isBefore(vigenteDesde)) {
            errores.add("vigenteHasta: no puede ser anterior al inicio");
        }
        if (dias.isEmpty() || dias.size() > MAXIMO_DIAS) {
            errores.add("dias: entre 1 y " + MAXIMO_DIAS);
        }
        for (int d = 0; d < dias.size(); d++) {
            DiaPlan dia = dias.get(d);
            String ruta = "dias[" + d + "]";
            if (dia == null) {
                errores.add(ruta + ": vacío");
                continue;
            }
            if (dia.nombre() == null || dia.nombre().length() > 40) {
                errores.add(ruta + ".nombre: obligatorio, hasta 40 caracteres");
            }
            if (dia.ejercicios().isEmpty() || dia.ejercicios().size() > MAXIMO_EJERCICIOS_POR_DIA) {
                errores.add(ruta + ".ejercicios: entre 1 y " + MAXIMO_EJERCICIOS_POR_DIA);
            }
            for (int e = 0; e < dia.ejercicios().size(); e++) {
                validarEjercicio(dia.ejercicios().get(e), ruta + ".ejercicios[" + e + "]", medidas, errores);
            }
        }
        return errores;
    }

    private static void validarEjercicio(EjercicioPlan ej, String ruta, Map<Long, String> medidas, List<String> errores) {
        if (ej == null) {
            errores.add(ruta + ": vacío");
            return;
        }
        String medida = ej.ejercicioId() == null ? null : medidas.get(ej.ejercicioId());
        if (medida == null) {
            errores.add(ruta + ".ejercicioId: el ejercicio no existe");
        }
        if (ej.descansoSeg() != null && (ej.descansoSeg() < 0 || ej.descansoSeg() > 900)) {
            errores.add(ruta + ".descansoSeg: entre 0 y 900 segundos");
        }
        if (ej.nota() != null && ej.nota().length() > 300) {
            errores.add(ruta + ".nota: hasta 300 caracteres");
        }
        if (EnlaceDeVideo.validar(ej.videoUrl()).isEmpty()) {
            errores.add(ruta + ".videoUrl: solo enlaces https de YouTube o Vimeo");
        }
        if (ej.series().isEmpty() || ej.series().size() > MAXIMO_SERIES) {
            errores.add(ruta + ".series: entre 1 y " + MAXIMO_SERIES);
        }
        for (int s = 0; s < ej.series().size(); s++) {
            SeriePlan serie = ej.series().get(s);
            String rutaSerie = ruta + ".series[" + s + "]";
            if (serie == null) {
                errores.add(rutaSerie + ": vacía");
                continue;
            }
            if ("TIEMPO".equals(medida)) {
                if (serie.segundos() == null || serie.segundos() < 1 || serie.segundos() > 7200 || serie.repeticiones() != null) {
                    errores.add(rutaSerie + ".segundos: entre 1 y 7200 (este ejercicio se mide en tiempo)");
                }
            } else if (medida != null) {
                if (serie.repeticiones() == null || serie.repeticiones() < 1 || serie.repeticiones() > 100 || serie.segundos() != null) {
                    errores.add(rutaSerie + ".repeticiones: entre 1 y 100");
                }
            }
            BigDecimal peso = serie.pesoSugerido();
            if (peso != null && (peso.signum() < 0 || peso.compareTo(PESO_MAXIMO) > 0 || peso.scale() > 2)) {
                errores.add(rutaSerie + ".pesoSugerido: entre 0 y 999,99 kg, con hasta 2 decimales");
            }
        }
    }
}
