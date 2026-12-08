package com.gimnasio.comercial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * ADR-0018 pasos 3 a 7, de punta a punta con MySQL real: cuotas, cuenta corriente, cobros con cada medio, recargos,
 * bonificaciones, anulación, caja por turno y la regla de deuda. Los tests que cambian la configuración del gimnasio
 * usan Sur, para no pisar a los demás.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CorreosEnMemoria.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CobrosIT extends MysqlPlataformaContenedor {

    private static final String CLAVE = "clave-larga-de-prueba-123";
    private static final String NORTE = "cobros-norte.localhost";
    private static final String SUR = "cobros-sur.localhost";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired Gimnasios gimnasios;
    @Autowired ServicioUsuarios usuarios;
    @Autowired BaseDelGimnasio base;
    @Autowired Planes planes;
    @Autowired Membresias membresias;
    @Autowired Cuotas cuotas;
    @Autowired ReglaDeAcceso reglaDeAcceso;
    @Autowired JsonMapper json;

    private GimnasioActual norte;
    private GimnasioActual sur;
    private Cookie admin;
    private Cookie recepcion;
    private Cookie adminSur;
    private LocalDate hoy;
    private long libre;
    private long paquete;

    @BeforeAll
    void preparar() throws Exception {
        norte = alta("cobros-norte", "Cobros Norte", NORTE);
        sur = alta("cobros-sur", "Cobros Sur", SUR);
        admin = sesion(norte, NORTE, "admin@cobros.com", "ADMINISTRADOR");
        recepcion = sesion(norte, NORTE, "recepcion@cobros.com", "RECEPCION");
        adminSur = sesion(sur, SUR, "admin@cobros.com", "ADMINISTRADOR");
        hoy = en(norte, planes::hoy);
        // Ingreso tardío apagado (día de corte 0): si no, un test que corre un día 20 o más vería bonificada la primera
        // cuota de cada alumno. El test de esa regla la prende y la vuelve a apagar.
        enviar(put("http://" + NORTE + "/api/cobros/configuracion"), admin, configuracion(0, false)).andExpect(status().isNoContent());
        enviar(put("http://" + SUR + "/api/cobros/configuracion"), adminSur, configuracion(0, false)).andExpect(status().isNoContent());
        libre = plan(norte, "Libre", "MENSUAL", null, null, "30000");
        paquete = plan(norte, "Personalizado 8", "PAQUETE", 8, 30, "48000");
        // La recepción abre su caja para poder cobrar en efectivo.
        enviar(post("http://" + NORTE + "/api/caja/turno/abrir"), recepcion, "{\"monto\":5000}").andExpect(status().isCreated());
    }

    @Test
    void asignarUnPlanGeneraLaCuotaDelMesYGenerarDeNuevoNoDuplica() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        JsonNode cuenta = cuenta(NORTE, alumno, recepcion);
        assertThat(dinero(cuenta.get("saldo"))).isEqualByComparingTo("30000");
        JsonNode cuota = cuenta.get("cuotas").get(0);
        assertThat(cuota.get("periodo").asString()).isEqualTo(ReglasDeCobro.periodo(hoy));
        assertThat(cuota.get("estado").asString()).isIn("PENDIENTE", "VENCIDA");
        assertThat(cuota.get("concepto").asString()).contains("Libre");

        // El job (o el botón) puede correr veinte veces: no duplica.
        enviar(post("http://" + NORTE + "/api/cobros/generar-cuotas"), admin, "").andExpect(status().isOk());
        enviar(post("http://" + NORTE + "/api/cobros/generar-cuotas"), admin, "").andExpect(status().isOk());
        assertThat(contar(norte, "SELECT COUNT(*) FROM cuota WHERE alumno_id = ?", alumno)).isEqualTo(1);
    }

    @Test
    void cobroEnEfectivoParcialTotalYConSaldoAFavorQueSeUsaEnElProximoCargo() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        JsonNode recibo = cobrar(NORTE, alumno, recepcion, "EFECTIVO", "10000", null, null, null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString().transform(this::leer);
        assertThat(dinero(recibo.get("total"))).isEqualByComparingTo("10000");
        assertThat(dinero(recibo.get("saldoDespues"))).isEqualByComparingTo("20000");

        cobrar(NORTE, alumno, recepcion, "EFECTIVO", "25000", null, null, null).andExpect(status().isCreated());
        JsonNode cuenta = cuenta(NORTE, alumno, recepcion);
        assertThat(cuenta.get("cuotas").get(0).get("estado").asString()).isEqualTo("PAGADA");
        assertThat(dinero(cuenta.get("saldoAFavor"))).isEqualByComparingTo("5000");
        assertThat(dinero(cuenta.get("saldo"))).isEqualByComparingTo("-5000");

        // El paquete nuevo usa los 5.000 a favor.
        enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/membresias"), recepcion, "{\"planId\":" + paquete + "}")
                .andExpect(status().isCreated());
        assertThat(dinero(cuenta(NORTE, alumno, recepcion).get("saldo"))).isEqualByComparingTo("43000");
        verificarInvariante(norte, alumno);
    }

    @Test
    void elMismoCobroDosVecesSeRegistraUnaSolaVez() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        String clave = UUID.randomUUID().toString();
        long uno = leer(cobrarCon(NORTE, alumno, recepcion, "EFECTIVO", "1000", null, null, null, clave)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("pagoId").asLong();
        long dos = leer(cobrarCon(NORTE, alumno, recepcion, "EFECTIVO", "1000", null, null, null, clave)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("pagoId").asLong();
        assertThat(dos).isEqualTo(uno);
        assertThat(dinero(cuenta(NORTE, alumno, recepcion).get("saldo"))).isEqualByComparingTo("29000");
    }

    @Test
    void cadaMedioPideSusDatosYUnComprobanteNoSeCargaDosVeces() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        cobrar(NORTE, alumno, recepcion, "TRANSFERENCIA", "1000", null, null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.startsWith("referencia:")));
        cobrar(NORTE, alumno, recepcion, "TRANSFERENCIA", "1000", "OP-777", null, null).andExpect(status().isCreated());
        cobrar(NORTE, alumno, recepcion, "TRANSFERENCIA", "1000", "OP-777", null, null).andExpect(status().isConflict());
        cobrar(NORTE, alumno, recepcion, "MERCADO_PAGO", "1000", "MP-123456", null, null).andExpect(status().isCreated());
        cobrar(NORTE, alumno, recepcion, "DEBITO", "1000", null, "0045", null).andExpect(status().isBadRequest());
        cobrar(NORTE, alumno, recepcion, "DEBITO", "1000", null, "0045", "12").andExpect(status().isCreated());
        cobrar(NORTE, alumno, recepcion, "CHEQUE", "1000", null, null, null).andExpect(status().isBadRequest());
        enviar(post("http://" + NORTE + "/api/alumnos/" + alumno + "/cobros"), recepcion,
                "{\"medio\":\"EFECTIVO\",\"monto\":10.005}").andExpect(status().isBadRequest());
        assertThat(dinero(cuenta(NORTE, alumno, recepcion).get("saldo"))).isEqualByComparingTo("27000");
    }

    @Test
    void sinCajaAbiertaNoSeCobraEnEfectivo() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        cobrar(NORTE, alumno, admin, "EFECTIVO", "1000", null, null, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errores[0]").value(org.hamcrest.Matchers.containsString("abrí tu caja")));
    }

    @Test
    void elRecargoDelCreditoSeCobraArribaYLaDeudaBajaLoQueSePago() throws Exception {
        long credito = en(sur, () -> base.jdbc().queryForObject("SELECT id FROM medio_pago WHERE codigo = 'CREDITO'", Long.class));
        enviar(put("http://" + SUR + "/api/cobros/medios/" + credito), adminSur, "{\"recargoPorcentaje\":10}")
                .andExpect(status().isNoContent());
        long planSur = plan(sur, "Libre Sur", "MENSUAL", null, null, "20000");
        long alumno = alumnoConPlan(sur, planSur);
        JsonNode recibo = leer(cobrar(SUR, alumno, adminSur, "CREDITO", "20000", null, "0099", "3")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(dinero(recibo.get("total"))).isEqualByComparingTo("22000");
        assertThat(dinero(recibo.get("recargoMedio"))).isEqualByComparingTo("2000");
        assertThat(dinero(recibo.get("saldoDespues"))).isEqualByComparingTo("0");
        verificarInvariante(sur, alumno);
    }

    @Test
    void elRecargoPorMoraSoloSiVinoDespuesDelVencimientoYQuedaFijoEnElPrimerPago() throws Exception {
        long conAsistencia = alumnoConPlan(norte, libre);
        long sinAsistencia = alumnoConPlan(norte, libre);
        // Una cuota del mes pasado, vencida el 10, impaga.
        long cuotaCon = cuotaVencidaDelMesPasado(conAsistencia, "10000");
        cuotaVencidaDelMesPasado(sinAsistencia, "10000");
        en(norte, () -> base.jdbc().update("INSERT INTO asistencia (alumno_id, fecha, entrada_ms) VALUES (?, ?, 1)",
                conAsistencia, hoy));

        // Paga 5.000: va primero a la cuota más vieja, a la que se le fija el recargo (10 % del saldo de 10.000).
        JsonNode recibo = leer(cobrar(NORTE, conAsistencia, recepcion, "EFECTIVO", "5000", null, null, null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(recibo.get("lineas").toString()).contains("Recargo por pago fuera de término");
        assertThat(saldoDeCuota(cuotaCon)).isEqualByComparingTo("6000"); // 10.000 + 1.000 − 5.000
        // Un segundo pago no vuelve a recargar.
        cobrar(NORTE, conAsistencia, recepcion, "EFECTIVO", "1000", null, null, null).andExpect(status().isCreated());
        assertThat(saldoDeCuota(cuotaCon)).isEqualByComparingTo("5000");

        // Quien no vino después del vencimiento paga sin recargo.
        cobrar(NORTE, sinAsistencia, recepcion, "EFECTIVO", "10000", null, null, null).andExpect(status().isCreated());
        assertThat(contar(norte, "SELECT COUNT(*) FROM movimiento_cuenta WHERE alumno_id = ? AND tipo = 'RECARGO_MORA'",
                sinAsistencia)).isZero();
        verificarInvariante(norte, conAsistencia);
    }

    @Test
    void elAdministradorAnulaUnCobroYLaDeudaVuelve() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        long pago = leer(cobrar(NORTE, alumno, recepcion, "TRANSFERENCIA", "30000", "OP-ANUL-1", null, null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("pagoId").asLong();
        String anular = "http://" + NORTE + "/api/alumnos/" + alumno + "/pagos/" + pago + "/anular";
        enviar(post(anular), recepcion, "{\"motivo\":\"Error de carga\"}").andExpect(status().isForbidden());
        enviar(post(anular), admin, "{}").andExpect(status().isBadRequest());
        enviar(post(anular), admin, "{\"motivo\":\"Error de carga\"}").andExpect(status().isNoContent());
        enviar(post(anular), admin, "{\"motivo\":\"Otra vez\"}").andExpect(status().isConflict());
        JsonNode cuenta = cuenta(NORTE, alumno, recepcion);
        assertThat(dinero(cuenta.get("saldo"))).isEqualByComparingTo("30000");
        assertThat(cuenta.get("cobros").get(0).get("anulado").asBoolean()).isTrue();
        // Nada se borró: el pago y la anulación quedan en el libro.
        assertThat(contar(norte, "SELECT COUNT(*) FROM movimiento_cuenta WHERE pago_id = ?", pago)).isEqualTo(2);
        // Anulado, el mismo número de operación se puede volver a cargar bien.
        cobrar(NORTE, alumno, recepcion, "TRANSFERENCIA", "30000", "OP-ANUL-1", null, null).andExpect(status().isCreated());
    }

    @Test
    void laBonificacionManualSeAplicaALaCuotaDelMesYSoloLaCargaElAdministrador() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        String url = "http://" + NORTE + "/api/alumnos/" + alumno + "/bonificaciones";
        String mitad = "{\"periodo\":\"" + ReglasDeCobro.periodo(hoy) + "\",\"tipo\":\"PORCENTAJE\",\"valor\":50,"
                + "\"motivo\":\"Vino a hablar: estuvo lesionado\"}";
        enviar(post(url), recepcion, mitad).andExpect(status().isForbidden());
        enviar(post(url), admin, "{\"periodo\":\"2020-01\",\"tipo\":\"MONTO\",\"valor\":1,\"motivo\":\"viejo\"}")
                .andExpect(status().isBadRequest());
        enviar(post(url), admin, mitad).andExpect(status().isCreated());
        assertThat(dinero(cuenta(NORTE, alumno, recepcion).get("saldo"))).isEqualByComparingTo("15000");

        // Una para el mes que viene queda pendiente y se puede anular.
        String siguiente = ReglasDeCobro.periodo(hoy.plusMonths(1));
        long futura = leer(enviar(post(url), admin, "{\"periodo\":\"" + siguiente
                + "\",\"tipo\":\"MONTO\",\"valor\":5000,\"motivo\":\"Promo de verano\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        enviar(post(url + "/" + futura + "/anular"), admin, "").andExpect(status().isNoContent());
        enviar(post(url + "/" + futura + "/anular"), admin, "").andExpect(status().isConflict());

        // Con la cuota ya pagada, no.
        cobrar(NORTE, alumno, recepcion, "EFECTIVO", "15000", null, null, null).andExpect(status().isCreated());
        enviar(post(url), admin, mitad).andExpect(status().isConflict());
    }

    @Test
    void ingresoTardioDeUnAlumnoNuevoNoPagaEseMes() throws Exception {
        // Día de corte = 1: cualquier alta de este mes es "tardía" (en Sur, para no afectar a los demás).
        enviar(put("http://" + SUR + "/api/cobros/configuracion"), adminSur, configuracion(1, false))
                .andExpect(status().isNoContent());
        try {
            long planSur = plan(sur, "Tardío Sur", "MENSUAL", null, null, "20000");
            long alumno = alumnoConPlan(sur, planSur);
            JsonNode cuenta = cuenta(SUR, alumno, adminSur);
            assertThat(dinero(cuenta.get("saldo"))).isEqualByComparingTo("0");
            assertThat(cuenta.get("cuotas").get(0).get("estado").asString()).isEqualTo("PAGADA");
            assertThat(cuenta.get("movimientos").toString()).contains("empieza a pagar el mes que viene");
        } finally {
            enviar(put("http://" + SUR + "/api/cobros/configuracion"), adminSur, configuracion(0, false))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void laConfiguracionSeValidaYSoloLaVeElAdministrador() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/cobros/configuracion").cookie(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.diaVencimiento").value(10))
                .andExpect(jsonPath("$.recargoTramos[0].dia").value(11));
        mvc.perform(get("http://" + NORTE + "/api/cobros/configuracion").cookie(recepcion)).andExpect(status().isForbidden());
        mvc.perform(get("http://" + NORTE + "/api/cobros/medios").cookie(recepcion)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codigo").value("EFECTIVO"));
        // Un tramo de recargo antes del vencimiento no tiene sentido.
        enviar(put("http://" + NORTE + "/api/cobros/configuracion"), admin, """
                {"diaGeneracion":1,"diaVencimiento":10,"recargoTramos":[{"dia":5,"tipo":"PORCENTAJE","valor":10}],
                 "diaCorteIngresoTardio":20,"bloquearPorDeuda":false,"diasTolerancia":5}""")
                .andExpect(status().isBadRequest());
        enviar(post("http://" + NORTE + "/api/cobros/generar-cuotas"), recepcion, "").andExpect(status().isForbidden());
    }

    @Test
    void laCajaSeCierraConElArqueoYElAdministradorVeLosTurnos() throws Exception {
        Cookie otra = sesion(norte, NORTE, "turno-tarde@cobros.com", "RECEPCION");
        enviar(post("http://" + NORTE + "/api/caja/turno/abrir"), otra, "{\"monto\":1000}").andExpect(status().isCreated());
        enviar(post("http://" + NORTE + "/api/caja/turno/abrir"), otra, "{\"monto\":1000}").andExpect(status().isConflict());
        long alumno = alumnoConPlan(norte, libre);
        cobrar(NORTE, alumno, otra, "EFECTIVO", "3000", null, null, null).andExpect(status().isCreated());
        JsonNode turno = leer(mvc.perform(get("http://" + NORTE + "/api/caja/turno").cookie(otra))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(dinero(turno.get("esperado"))).isEqualByComparingTo("4000");

        enviar(post("http://" + NORTE + "/api/caja/turno/cerrar"), otra, "{\"monto\":3900}").andExpect(status().isNoContent());
        mvc.perform(get("http://" + NORTE + "/api/caja/turno").cookie(otra)).andExpect(status().isNoContent());
        JsonNode turnos = leer(mvc.perform(get("http://" + NORTE + "/api/caja/turnos").cookie(admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode cerrado = turnos.get(0);
        assertThat(dinero(cerrado.get("diferencia"))).isEqualByComparingTo("-100");
        mvc.perform(get("http://" + NORTE + "/api/caja/turnos").cookie(otra)).andExpect(status().isForbidden());
    }

    @Test
    void conElBloqueoPrendidoQuienDebeUnaCuotaVencidaNoPasa() throws Exception {
        long planSur = plan(sur, "Bloqueo Sur", "MENSUAL", null, null, "20000");
        long alumno = alumnoConPlan(sur, planSur);
        en(sur, () -> {
            String pasado = ReglasDeCobro.periodo(hoy.minusMonths(1));
            long membresia = base.jdbc().queryForObject("SELECT MAX(id) FROM membresia WHERE alumno_id = ?", Long.class, alumno);
            base.jdbc().update("""
                    INSERT INTO cuota (alumno_id, membresia_id, plan_nombre, tipo, periodo, monto_base, vence)
                    VALUES (?, ?, 'Bloqueo Sur', 'MENSUAL', ?, 20000, ?)""", alumno, membresia, pasado,
                    hoy.minusMonths(1).withDayOfMonth(10));
            long cuota = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            base.jdbc().update("""
                    INSERT INTO movimiento_cuenta (alumno_id, fecha, tipo, importe, cuota_id, descripcion, creado_por)
                    VALUES (?, ?, 'CARGO_CUOTA', 20000, ?, 'Cuota vieja', 'test')""", alumno, hoy, cuota);
            return null;
        });
        assertThat(en(sur, () -> reglaDeAcceso.motivoDeBloqueo(alumno))).isEmpty(); // apagado por defecto
        enviar(put("http://" + SUR + "/api/cobros/configuracion"), adminSur, configuracion(0, true))
                .andExpect(status().isNoContent());
        try {
            assertThat(en(sur, () -> reglaDeAcceso.motivoDeBloqueo(alumno))).contains(ReglaDeAcceso.MENSAJE);
            // La recepción puede dejarlo pasar igual, pero se le avisa.
            enviar(post("http://" + SUR + "/api/alumnos/" + alumno + "/asistencia"), adminSur, "")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.debeVencida").value(true));
            // Pagando, puede entrar.
            cobrar(SUR, alumno, adminSur, "TRANSFERENCIA", "60000", "OP-BLOQ", null, null).andExpect(status().isCreated());
            assertThat(en(sur, () -> reglaDeAcceso.motivoDeBloqueo(alumno))).isEmpty();
        } finally {
            enviar(put("http://" + SUR + "/api/cobros/configuracion"), adminSur, configuracion(0, false))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void otroGimnasioNoVeNiCobraEnLaCuentaDeEste() throws Exception {
        long alumno = alumnoConPlan(norte, libre);
        // Sur tiene sus propios alumnos: se usa un id que en Sur no existe.
        long inexistenteEnSur = 900_000 + alumno;
        mvc.perform(get("http://" + SUR + "/api/alumnos/" + inexistenteEnSur + "/cuenta").cookie(adminSur))
                .andExpect(status().isNotFound());
        cobrar(SUR, inexistenteEnSur, adminSur, "TRANSFERENCIA", "100", "OP-X", null, null).andExpect(status().isNotFound());
        assertThat(dinero(cuenta(NORTE, alumno, admin).get("saldo"))).isEqualByComparingTo("30000");
    }

    // ------------------------------------------------------------------ auxiliares

    /** Lo que suman las cuotas más lo que está a cuenta es el saldo del libro (ADR-0018 §7). */
    private void verificarInvariante(GimnasioActual g, long alumno) throws Exception {
        en(g, () -> {
            BigDecimal porCuota = base.jdbc().queryForObject("""
                    SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE alumno_id = ? AND cuota_id IS NOT NULL""",
                    BigDecimal.class, alumno);
            BigDecimal aCuenta = base.jdbc().queryForObject("""
                    SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE alumno_id = ? AND cuota_id IS NULL""",
                    BigDecimal.class, alumno);
            BigDecimal total = base.jdbc().queryForObject(
                    "SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE alumno_id = ?", BigDecimal.class, alumno);
            assertThat(porCuota.add(aCuenta)).isEqualByComparingTo(total);
            // Ninguna cuota queda con saldo negativo: los pagos se imputan hasta cubrirla.
            assertThat(base.jdbc().queryForObject("""
                    SELECT COUNT(*) FROM (SELECT cuota_id FROM movimiento_cuenta WHERE alumno_id = ? AND cuota_id IS NOT NULL
                    GROUP BY cuota_id HAVING SUM(importe) < 0) x""", Integer.class, alumno)).isZero();
            return null;
        });
    }

    private long cuotaVencidaDelMesPasado(long alumno, String monto) throws Exception {
        return en(norte, () -> {
            String pasado = ReglasDeCobro.periodo(hoy.minusMonths(1));
            long membresia = base.jdbc().queryForObject("SELECT MAX(id) FROM membresia WHERE alumno_id = ?", Long.class, alumno);
            base.jdbc().update("""
                    INSERT INTO cuota (alumno_id, membresia_id, plan_nombre, tipo, periodo, monto_base, vence)
                    VALUES (?, ?, 'Libre', 'MENSUAL', ?, ?, ?)""", alumno, membresia, pasado, new BigDecimal(monto),
                    hoy.minusMonths(1).withDayOfMonth(10));
            long cuota = base.jdbc().queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            base.jdbc().update("""
                    INSERT INTO movimiento_cuenta (alumno_id, fecha, tipo, importe, cuota_id, descripcion, creado_por)
                    VALUES (?, ?, 'CARGO_CUOTA', ?, ?, 'Cuota del mes pasado', 'test')""", alumno, hoy, new BigDecimal(monto),
                    cuota);
            return cuota;
        });
    }

    private BigDecimal saldoDeCuota(long cuota) throws Exception {
        return en(norte, () -> base.jdbc().queryForObject(
                "SELECT COALESCE(SUM(importe), 0) FROM movimiento_cuenta WHERE cuota_id = ?", BigDecimal.class, cuota));
    }

    private static String configuracion(int diaCorte, boolean bloquear) {
        return """
                {"diaGeneracion":1,"diaVencimiento":10,"recargoTramos":[{"dia":11,"tipo":"PORCENTAJE","valor":10}],
                 "diaCorteIngresoTardio":%d,"bloquearPorDeuda":%b,"diasTolerancia":5}""".formatted(diaCorte, bloquear);
    }

    private ResultActions cobrar(String host, long alumno, Cookie quien, String medio, String monto, String referencia,
            String lote, String cupon) throws Exception {
        return cobrarCon(host, alumno, quien, medio, monto, referencia, lote, cupon, UUID.randomUUID().toString());
    }

    private ResultActions cobrarCon(String host, long alumno, Cookie quien, String medio, String monto, String referencia,
            String lote, String cupon, String clave) throws Exception {
        String cuerpo = "{\"medio\":\"%s\",\"monto\":%s,\"referencia\":%s,\"lote\":%s,\"cupon\":%s,\"claveIdempotencia\":\"%s\"}"
                .formatted(medio, monto, texto(referencia), texto(lote), texto(cupon), clave);
        return enviar(post("http://" + host + "/api/alumnos/" + alumno + "/cobros"), quien, cuerpo);
    }

    private static String texto(String valor) {
        return valor == null ? "null" : "\"" + valor + "\"";
    }

    private JsonNode cuenta(String host, long alumno, Cookie quien) throws Exception {
        return leer(mvc.perform(get("http://" + host + "/api/alumnos/" + alumno + "/cuenta").cookie(quien))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode leer(String texto) {
        return json.readTree(texto);
    }

    private static BigDecimal dinero(JsonNode valor) {
        return valor.decimalValue();
    }

    private long alumnoConPlan(GimnasioActual g, long planId) throws Exception {
        long alumno = en(g, () -> {
            base.jdbc().update("""
                    INSERT INTO alumno (nombre, apellido, celular, fecha_nacimiento, estado)
                    VALUES ('Leo', 'Prueba', '1155550000', '1990-05-10', 'ACTIVO')""");
            return base.jdbc().queryForObject("SELECT MAX(id) FROM alumno", Long.class);
        });
        Resultado r = en(g, () -> membresias.asignar(alumno, planId, null, "test"));
        assertThat(r.estado()).isEqualTo(Resultado.Estado.OK);
        return alumno;
    }

    private long plan(GimnasioActual g, String nombre, String tipo, Integer clases, Integer dias, String precio)
            throws Exception {
        Resultado r = en(g, () -> planes.crear(new DatosPlan(nombre, null, tipo, clases, dias, new BigDecimal(precio),
                hoy.withDayOfMonth(1)), "test"));
        assertThat(r.estado()).isEqualTo(Resultado.Estado.OK);
        return r.id();
    }

    private int contar(GimnasioActual g, String sql, long id) throws Exception {
        return en(g, () -> base.jdbc().queryForObject(sql, Integer.class, id));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, Cookie sesion, String cuerpo) throws Exception {
        String host = pedido.buildRequest(new org.springframework.mock.web.MockServletContext()).getServerName();
        Cookie csrf = cookieCsrf(host);
        return mvc.perform(pedido.cookie(csrf, sesion).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private Cookie sesion(GimnasioActual gimnasio, String host, String email, String rol) throws Exception {
        ContextoGimnasio.ejecutarPara(gimnasio, () -> {
            usuarios.crearActivoSiNoExiste(email, "Persona de prueba", CLAVE);
            usuarios.asignarRol(email, rol);
            return null;
        });
        Cookie csrf = cookieCsrf(host);
        Cookie sesion = mvc.perform(post("http://" + host + "/api/sesion/ingresar").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"clave\":\"" + CLAVE + "\"}"))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("__Host-SESION");
        assertThat(sesion).isNotNull();
        return sesion;
    }

    private Cookie cookieCsrf(String host) throws Exception {
        return mvc.perform(get("http://" + host + "/api/sesion/csrf")).andReturn().getResponse().getCookie("__Host-XSRF-TOKEN");
    }

    private GimnasioActual alta(String slug, String nombre, String host) {
        long id = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(host))).gimnasioId();
        return gimnasios.activoPorId(id).orElseThrow();
    }

    private <T> T en(GimnasioActual g, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(g, operacion);
    }
}
