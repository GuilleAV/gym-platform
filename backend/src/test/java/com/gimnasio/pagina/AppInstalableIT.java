package com.gimnasio.pagina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.ZoneId;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.aprovisionamiento.AltaGimnasio;
import com.gimnasio.plataforma.aprovisionamiento.ResultadoAlta;
import com.gimnasio.plataforma.aprovisionamiento.ServicioAprovisionamiento;
import com.gimnasio.soporte.MysqlPlataformaContenedor;

/** ADR-0015: cada dominio da el manifiesto y los íconos de SU gimnasio, sin sesión. */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AppInstalableIT extends MysqlPlataformaContenedor {

    private static final String NORTE = "app-norte.localhost";
    private static final String SUR = "app-sur.localhost";

    @Autowired MockMvc mvc;
    @Autowired ServicioAprovisionamiento aprovisionamiento;
    @Autowired ServicioPagina pagina;

    @BeforeAll
    void preparar() throws Exception {
        alta("app-norte", "Gym Norte", NORTE);
        GimnasioActual sur = alta("app-sur", "Power Fit Center Palermo", SUR);
        ContextoGimnasio.ejecutarPara(sur, () -> {
            pagina.guardarTema(new Tema(null, "#B91C1C", "#111827"), "test");
            return null;
        });
    }

    @Test
    void cadaDominioTieneElManifiestoDeSuGimnasio() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/app/manifest.webmanifest")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/manifest+json"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=3600")))
                .andExpect(jsonPath("$.name").value("Gym Norte"))
                .andExpect(jsonPath("$.short_name").value("Gym Norte"))
                .andExpect(jsonPath("$.theme_color").value(Tema.POR_DEFECTO.colorPrincipal()))
                .andExpect(jsonPath("$.start_url").value("/ingresar"))
                .andExpect(jsonPath("$.display").value("standalone"))
                .andExpect(jsonPath("$.icons.length()").value(3))
                .andExpect(jsonPath("$.icons[2].purpose").value("maskable"));
        mvc.perform(get("http://" + SUR + "/api/app/manifest.webmanifest"))
                .andExpect(jsonPath("$.name").value("Power Fit Center Palermo"))
                .andExpect(jsonPath("$.short_name").value("Power Fit"))
                .andExpect(jsonPath("$.theme_color").value("#B91C1C"));
    }

    @Test
    void elIconoEsUnPngDelTamanioPedidoConElColorDelGimnasio() throws Exception {
        byte[] png = mvc.perform(get("http://" + SUR + "/api/app/icono-192.png")).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andReturn().getResponse().getContentAsByteArray();
        BufferedImage imagen = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(imagen.getWidth()).isEqualTo(192);
        assertThat(new Color(imagen.getRGB(2, 2))).isEqualTo(new Color(0xB91C1C));

        byte[] otro = mvc.perform(get("http://" + NORTE + "/api/app/icono-192.png")).andReturn().getResponse()
                .getContentAsByteArray();
        assertThat(new Color(ImageIO.read(new ByteArrayInputStream(otro)).getRGB(2, 2)))
                .isEqualTo(Color.decode(Tema.POR_DEFECTO.colorPrincipal()));
    }

    @Test
    void unTamanioQueNoExisteDa404YUnDominioDesconocidoTambien() throws Exception {
        mvc.perform(get("http://" + NORTE + "/api/app/icono-4000.png")).andExpect(status().isNotFound());
        mvc.perform(get("http://no-existe.localhost/api/app/manifest.webmanifest")).andExpect(status().isNotFound());
    }

    private GimnasioActual alta(String slug, String nombre, String host) {
        ResultadoAlta resultado = aprovisionamiento.darDeAlta(new AltaGimnasio(slug, nombre, List.of(host)));
        return new GimnasioActual(resultado.gimnasioId(), slug, nombre, ZoneId.of("UTC"));
    }
}
