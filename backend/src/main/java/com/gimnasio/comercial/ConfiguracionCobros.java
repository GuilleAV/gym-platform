package com.gimnasio.comercial;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.plataforma.BaseDelGimnasio;

/**
 * Los parámetros de cobro del gimnasio actual (ADR-0018 §10), guardados en {@code configuracion_gimnasio}. Si una
 * clave falta o tiene un valor roto, se usa el valor por defecto: un dato mal cargado no puede frenar los cobros.
 */
@Service
public class ConfiguracionCobros {

    /** Todos los parámetros juntos. */
    public record Parametros(int diaGeneracion, int diaVencimiento, List<ReglasDeCobro.Tramo> recargoTramos,
            int diaCorteIngresoTardio, boolean bloquearPorDeuda, int diasTolerancia) {

        public List<String> errores() {
            List<String> errores = new ArrayList<>();
            rango(errores, "diaGeneracion", diaGeneracion, 1, 28);
            rango(errores, "diaVencimiento", diaVencimiento, 1, 28);
            rango(errores, "diaCorteIngresoTardio", diaCorteIngresoTardio, 0, 31); // 0 = no se usa
            rango(errores, "diasTolerancia", diasTolerancia, 0, 60);
            if (recargoTramos == null) {
                errores.add("recargoTramos: obligatorio (puede ser una lista vacía)");
            } else {
                errores.addAll(ReglasDeCobro.erroresDeTramos(recargoTramos));
                if (recargoTramos.stream().anyMatch(t -> t.dia() <= diaVencimiento)) {
                    errores.add("recargoTramos: el recargo empieza después del vencimiento (día " + diaVencimiento + ")");
                }
            }
            return errores;
        }

        private static void rango(List<String> errores, String campo, int valor, int min, int max) {
            if (valor < min || valor > max) {
                errores.add(campo + ": de " + min + " a " + max);
            }
        }
    }

    static final Parametros POR_DEFECTO = new Parametros(1, 10,
            List.of(new ReglasDeCobro.Tramo(11, ReglasDeCobro.TipoValor.PORCENTAJE, new BigDecimal("10"))), 20, false, 5);

    private final BaseDelGimnasio base;
    private final Auditoria auditoria;

    public ConfiguracionCobros(BaseDelGimnasio base, Auditoria auditoria) {
        this.base = base;
        this.auditoria = auditoria;
    }

    public Parametros parametros() {
        Map<String, String> valores = base.jdbc().query(
                "SELECT clave, valor FROM configuracion_gimnasio WHERE clave LIKE 'cuota.%' OR clave LIKE 'acceso.%'",
                (rs, n) -> Map.entry(rs.getString(1), rs.getString(2))).stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        Parametros d = POR_DEFECTO;
        List<ReglasDeCobro.Tramo> tramos;
        try {
            tramos = ReglasDeCobro.leerTramos(valores.get("cuota.recargo_tramos"));
        } catch (RuntimeException roto) {
            tramos = d.recargoTramos();
        }
        return new Parametros(entero(valores, "cuota.dia_generacion", d.diaGeneracion()),
                entero(valores, "cuota.dia_vencimiento", d.diaVencimiento()),
                valores.containsKey("cuota.recargo_tramos") ? tramos : d.recargoTramos(),
                entero(valores, "cuota.dia_corte_ingreso_tardio", d.diaCorteIngresoTardio()),
                "true".equals(valores.getOrDefault("acceso.bloquear_por_deuda", String.valueOf(d.bloquearPorDeuda()))),
                entero(valores, "acceso.dias_tolerancia", d.diasTolerancia()));
    }

    /** Guarda todos los parámetros (ya validados). */
    public void guardar(Parametros p, String actor) {
        base.enTransaccion(() -> {
            poner("cuota.dia_generacion", String.valueOf(p.diaGeneracion()));
            poner("cuota.dia_vencimiento", String.valueOf(p.diaVencimiento()));
            poner("cuota.recargo_tramos", ReglasDeCobro.escribirTramos(p.recargoTramos()));
            poner("cuota.dia_corte_ingreso_tardio", String.valueOf(p.diaCorteIngresoTardio()));
            poner("acceso.bloquear_por_deuda", String.valueOf(p.bloquearPorDeuda()));
            poner("acceso.dias_tolerancia", String.valueOf(p.diasTolerancia()));
            auditoria.registrar(actor, "COBROS_CONFIGURADOS", "configuracion", null,
                    "vence " + p.diaVencimiento() + ", recargo " + ReglasDeCobro.escribirTramos(p.recargoTramos())
                            + ", bloqueo " + p.bloquearPorDeuda());
            return null;
        });
    }

    private void poner(String clave, String valor) {
        base.jdbc().update("""
                INSERT INTO configuracion_gimnasio (clave, valor) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE valor = VALUES(valor)""", clave, valor);
    }

    private static int entero(Map<String, String> valores, String clave, int porDefecto) {
        try {
            return Integer.parseInt(valores.getOrDefault(clave, String.valueOf(porDefecto)).strip());
        } catch (NumberFormatException roto) {
            return porDefecto;
        }
    }
}
