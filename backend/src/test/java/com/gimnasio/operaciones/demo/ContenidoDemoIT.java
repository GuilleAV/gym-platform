package com.gimnasio.operaciones.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.gimnasio.inscripcion.ServicioInscripcion;
import com.gimnasio.inscripcion.SolicitudesWeb;
import com.gimnasio.multimedia.ProcesadorDeMedia;
import com.gimnasio.multimedia.ServicioMedia;
import com.gimnasio.pagina.ServicioPagina;
import com.gimnasio.plataforma.AltaDeGimnasios;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;
import com.gimnasio.soporte.CorreosEnMemoria;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

/** El contenido de ejemplo del perfil demo: lo que se ve al mostrar el sistema, y que se carga una sola vez. */
@SpringBootTest
@Import(CorreosEnMemoria.class)
class ContenidoDemoIT extends MysqlPlataformaContenedor {

    @Autowired AltaDeGimnasios altas;
    @Autowired Gimnasios gimnasios;
    @Autowired ServicioMedia media;
    @Autowired ProcesadorDeMedia procesador;
    @Autowired ServicioPagina paginas;
    @Autowired ServicioInscripcion inscripciones;
    @Autowired SolicitudesWeb solicitudes;
    @Autowired BaseDelGimnasio base;

    @Test
    void armaLaPaginaConFotosYDejaAlumnosYSolicitudes_unaSolaVez() throws Exception {
        GimnasioActual gym = altas.darDeAlta("demo-it", "Demo IT", "demo-it.localhost");
        ContenidoDemo contenido = new ContenidoDemo(gimnasios, media, procesador, paginas, inscripciones, solicitudes);
        ContenidoDemo.Perfil perfil = ContenidoDemo.PERFILES.getFirst();

        assertThat(contenido.cargar(gym, perfil)).isTrue();

        ServicioPagina.PaginaPublica pagina = en(gym, paginas::publicada);
        assertThat(pagina.publicada()).isTrue();
        assertThat(pagina.bloques()).hasSize(8);
        assertThat(pagina.tema().colorPrincipal()).isEqualTo(perfil.colorPrincipal());
        assertThat(pagina.tema().logo()).isNotNull();
        assertThat(contar(gym, "SELECT COUNT(*) FROM media WHERE estado = 'LISTO' AND visibilidad = 'PUBLICA'"))
                .as("el logo y las 6 ilustraciones, procesados").isEqualTo(7);
        assertThat(contar(gym, "SELECT COUNT(*) FROM inscripcion WHERE estado = 'FICHA_PENDIENTE'")).isEqualTo(4);
        assertThat(contar(gym, "SELECT COUNT(*) FROM alumno WHERE email IS NULL")).as("una alumna sin correo").isEqualTo(1);
        assertThat(en(gym, solicitudes::pendientes)).hasSize(2);

        // Segunda vez (reiniciar la app): ya tiene la página publicada, no toca nada.
        assertThat(contenido.cargar(gym, perfil)).isFalse();
        assertThat(contar(gym, "SELECT COUNT(*) FROM media")).isEqualTo(7);
        assertThat(contar(gym, "SELECT COUNT(*) FROM inscripcion")).isEqualTo(4);
        assertThat(en(gym, solicitudes::pendientes)).hasSize(2);
    }

    private int contar(GimnasioActual gym, String sql) throws Exception {
        return en(gym, () -> base.jdbc().queryForObject(sql, Integer.class));
    }

    private static <T> T en(GimnasioActual gym, Callable<T> operacion) throws Exception {
        return ContextoGimnasio.ejecutarPara(gym, operacion);
    }
}
