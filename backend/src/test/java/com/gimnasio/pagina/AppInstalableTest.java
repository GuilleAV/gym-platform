package com.gimnasio.pagina;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** ADR-0015: el nombre corto y el ícono genérico, sin base ni Spring. */
class AppInstalableTest {

    @ParameterizedTest
    @CsvSource({
            "Gym Norte, Gym Norte",
            "Power Fit Center Palermo, Power Fit",
            "Superentrenamientos, Superentrena",
            "Gimnasio El Fuerte, Gimnasio El",
    })
    void elNombreCortoEntraDebajoDelIcono(String nombre, String esperado) {
        assertThat(AppInstalable.nombreCorto(nombre)).isEqualTo(esperado).hasSizeLessThanOrEqualTo(12);
    }

    @Test
    void sinLogoDibujaUnaMancuernaBlancaSobreElColorPrincipal() throws Exception {
        AppInstalable app = new AppInstalable(null, null);
        byte[] png = app.dibujar(512, new Tema(null, "#123456", "#F59E0B"));
        BufferedImage imagen = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(imagen.getWidth()).isEqualTo(512);
        assertThat(imagen.getHeight()).isEqualTo(512);
        assertThat(new Color(imagen.getRGB(5, 5))).as("fondo: el color principal").isEqualTo(new Color(0x123456));
        assertThat(new Color(imagen.getRGB(256, 256))).as("centro: la barra blanca").isEqualTo(Color.WHITE);
        // Nada blanco fuera de la zona segura (el 60 % central) que Android puede recortar.
        for (int i = 0; i < 512; i += 4) {
            assertThat(new Color(imagen.getRGB(i, 40))).isEqualTo(new Color(0x123456));
            assertThat(new Color(imagen.getRGB(40, i))).isEqualTo(new Color(0x123456));
        }
    }

    @Test
    void laVersionCambiaSiCambiaElLogoOElColor() {
        String base = AppInstalable.version(new Tema(null, "#123456", "#000000"));
        assertThat(AppInstalable.version(new Tema(null, "#123456", "#FFFFFF"))).as("el secundario no está en el ícono")
                .isEqualTo(base);
        assertThat(AppInstalable.version(new Tema(null, "#654321", "#000000"))).isNotEqualTo(base);
        assertThat(AppInstalable.version(new Tema("abc", "#123456", "#000000"))).isNotEqualTo(base);
    }
}
