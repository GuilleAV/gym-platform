package com.gimnasio.operaciones.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.gimnasio.entrenamiento.Entrenamientos;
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

/** El entrenamiento de ejemplo de la Fase 1: lo que se muestra al gimnasio, cargado una sola vez. */
@SpringBootTest
@Import(CorreosEnMemoria.class)
class EntrenamientoDemoIT extends MysqlPlataformaContenedor {

    private static final String SLUG = "demo-ent";

    @Autowired AltaDeGimnasios altas;
    @Autowired Gimnasios gimnasios;
    @Autowired BaseDelGimnasio base;
    @Autowired ServicioUsuarios usuarios;
    @Autowired FichasDeProfesor fichas;
    @Autowired Rutinas rutinas;
    @Autowired PinesDeKiosco pines;
    @Autowired PostulacionesProfesor postulaciones;
    @Autowired Entrenamientos entrenamientos;

    @Test
    void cargaProfesorAlumnaRutinaHistorialYPinesUnaSolaVez() throws Exception {
        GimnasioActual gym = altas.darDeAlta(SLUG, "Demo Ent", SLUG + ".localhost");
        en(gym, () -> {
            usuarios.crearActivoSiNoExiste(EntrenamientoDemo.profesor(SLUG), "Martín Ríos", "clave-demo-1234");
            usuarios.asignarRol(EntrenamientoDemo.profesor(SLUG), "PROFESOR");
            usuarios.crearActivoSiNoExiste(EntrenamientoDemo.alumna(SLUG), "Valentina Sosa", "clave-demo-1234");
            usuarios.asignarRol(EntrenamientoDemo.alumna(SLUG), "ALUMNO");
            return null;
        });
        EntrenamientoDemo demo = new EntrenamientoDemo(gimnasios, base, usuarios, fichas, rutinas, pines, postulaciones);

        assertThat(demo.cargar(gym, SLUG)).isTrue();

        long profe = en(gym, () -> usuarios.idDe(EntrenamientoDemo.profesor(SLUG)).orElseThrow());
        assertThat(en(gym, () -> fichas.de(profe)).orElseThrow().visibleEnWeb()).isTrue();
        assertThat(contar(gym, "SELECT COUNT(*) FROM rutina_version WHERE estado = 'PUBLICADA'")).isEqualTo(1);
        assertThat(contar(gym, "SELECT COUNT(*) FROM sesion_entrenamiento WHERE estado = 'TERMINADA'")).isEqualTo(12);
        long valentina = contar(gym, "SELECT id FROM alumno WHERE dni = '" + EntrenamientoDemo.DNI_ALUMNA + "'");
        long sentadilla = contar(gym, "SELECT id FROM ejercicio WHERE codigo = 'SENTADILLA_BARRA'");
        var progreso = en(gym, () -> entrenamientos.progreso(valentina, sentadilla));
        assertThat(progreso).hasSize(4);
        assertThat(progreso.getFirst().pesoMaximo()).isEqualByComparingTo("42.50");
        assertThat(progreso.getLast().pesoMaximo()).isEqualByComparingTo("50.00");
        assertThat(en(gym, () -> pines.verificar(Optional.of(valentina), 0, EntrenamientoDemo.PIN_ALUMNA)))
                .isInstanceOf(PinesDeKiosco.Verificacion.Correcto.class);
        assertThat(en(gym, postulaciones::pendientes)).hasSize(1);
        assertThat(en(gym, () -> usuarios.idDe(EntrenamientoDemo.alumna(SLUG)).flatMap(id ->
                base.jdbc().queryForList("SELECT id FROM alumno WHERE usuario_id = ?", Long.class, id).stream().findFirst())))
                .as("la alumna de ejemplo puede entrar a la app con su cuenta").contains(valentina);

        // Segunda vez (reiniciar la app): ya tiene una rutina, no toca nada.
        assertThat(demo.cargar(gym, SLUG)).isFalse();
        assertThat(contar(gym, "SELECT COUNT(*) FROM rutina")).isEqualTo(1);
        assertThat(contar(gym, "SELECT COUNT(*) FROM alumno")).isEqualTo(2);
    }

    private long contar(GimnasioActual gym, String sql) throws Exception {
        return en(gym, () -> base.jdbc().queryForObject(sql, Long.class));
    }

    private static <T> T en(GimnasioActual gym, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gym, operacion);
    }
}
