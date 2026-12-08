package com.gimnasio.operaciones.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.gimnasio.comercial.Bonificaciones;
import com.gimnasio.comercial.Caja;
import com.gimnasio.comercial.Cobros;
import com.gimnasio.comercial.CuentaCorriente;
import com.gimnasio.comercial.Membresias;
import com.gimnasio.comercial.Planes;
import com.gimnasio.entrenamiento.Rutinas;
import com.gimnasio.identidad.ServicioUsuarios;
import com.gimnasio.inscripcion.PostulacionesProfesor;
import com.gimnasio.kiosco.PinesDeKiosco;
import com.gimnasio.plataforma.AltaDeGimnasios;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.profesores.FichasDeProfesor;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

/** Los cobros de ejemplo (ADR-0018): lo que se muestra al gimnasio, cargado una sola vez. */
@SpringBootTest
@Import(CorreosEnMemoria.class)
class CobrosDemoIT extends MysqlPlataformaContenedor {

    private static final String SLUG = "demo-cob";

    @Autowired AltaDeGimnasios altas;
    @Autowired Gimnasios gimnasios;
    @Autowired BaseDelGimnasio base;
    @Autowired ServicioUsuarios usuarios;
    @Autowired FichasDeProfesor fichas;
    @Autowired Rutinas rutinas;
    @Autowired PinesDeKiosco pines;
    @Autowired PostulacionesProfesor postulaciones;
    @Autowired Planes planes;
    @Autowired Membresias membresias;
    @Autowired Cobros cobros;
    @Autowired Caja caja;
    @Autowired Bonificaciones bonificaciones;
    @Autowired CuentaCorriente cuentas;
    @Autowired Clock reloj;

    @Test
    void cargaPlanesMembresiasDeudaCobrosYCajaUnaSolaVez() throws Exception {
        GimnasioActual gym = altas.darDeAlta(SLUG, "Demo Cob", SLUG + ".localhost");
        en(gym, () -> {
            usuarios.crearActivoSiNoExiste("recepcion@" + SLUG + ".localhost", "Rita", "clave-demo-1234");
            usuarios.asignarRol("recepcion@" + SLUG + ".localhost", "RECEPCION");
            return null;
        });
        // Valentina y Carlos los crea el entrenamiento de ejemplo.
        new EntrenamientoDemo(gimnasios, base, usuarios, fichas, rutinas, pines, postulaciones).cargar(gym, SLUG);
        CobrosDemo demo = new CobrosDemo(gimnasios, base, planes, membresias, cobros, caja, bonificaciones, usuarios, reloj);

        assertThat(demo.cargar(gym, SLUG)).isTrue();

        assertThat(contar(gym, "SELECT COUNT(*) FROM plan")).isEqualTo(3);
        assertThat(contar(gym, "SELECT COUNT(*) FROM plan_precio")).isEqualTo(4); // con el aumento programado
        long valentina = contar(gym, "SELECT id FROM alumno WHERE dni = '" + EntrenamientoDemo.DNI_ALUMNA + "'");
        long carlos = contar(gym, "SELECT id FROM alumno WHERE dni = '" + EntrenamientoDemo.DNI_SIN_APP + "'");
        // Valentina pagó el mes.
        assertThat(en(gym, () -> cuentas.de(valentina)).orElseThrow().saldo()).isEqualByComparingTo("0");
        // Carlos debe el mes pasado (vencido, con recargo si paga hoy) y este.
        var cuentaCarlos = en(gym, () -> cuentas.de(carlos)).orElseThrow();
        assertThat(cuentaCarlos.saldo()).isEqualByComparingTo("70000");
        assertThat(cuentaCarlos.cuotas()).anyMatch(q -> "VENCIDA".equals(q.estado()) && q.recargoHoy().signum() > 0);
        // La caja de la recepción quedó abierta.
        String rita = "usuario:" + en(gym, () -> usuarios.idDe("recepcion@" + SLUG + ".localhost").orElseThrow());
        assertThat(en(gym, () -> caja.abiertoDe(rita))).isPresent();

        // Segunda vez (reiniciar la app): ya tiene planes, no toca nada.
        assertThat(demo.cargar(gym, SLUG)).isFalse();
        assertThat(contar(gym, "SELECT COUNT(*) FROM plan")).isEqualTo(3);
    }

    private long contar(GimnasioActual gym, String sql) throws Exception {
        return en(gym, () -> base.jdbc().queryForObject(sql, Long.class));
    }

    private static <T> T en(GimnasioActual gym, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gym, operacion);
    }
}
