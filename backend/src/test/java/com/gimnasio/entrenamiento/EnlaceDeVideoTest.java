package com.gimnasio.entrenamiento;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EnlaceDeVideoTest {

    @Test
    void aceptaYoutubeYVimeoPorHttpsYVacioComoSinVideo() {
        assertThat(EnlaceDeVideo.validar("https://www.youtube.com/watch?v=abc123")).contains("https://www.youtube.com/watch?v=abc123");
        assertThat(EnlaceDeVideo.validar(" https://youtu.be/abc123 ")).contains("https://youtu.be/abc123");
        assertThat(EnlaceDeVideo.validar("https://vimeo.com/12345")).isPresent();
        assertThat(EnlaceDeVideo.validar(null)).contains("");
        assertThat(EnlaceDeVideo.validar("  ")).contains("");
    }

    @Test
    void rechazaOtrosSitiosHttpYTrucos() {
        assertThat(EnlaceDeVideo.validar("http://www.youtube.com/watch?v=abc")).isEmpty();
        assertThat(EnlaceDeVideo.validar("https://youtube.com.malicioso.com/x")).isEmpty();
        assertThat(EnlaceDeVideo.validar("https://usuario@youtube.com/x")).isEmpty();
        assertThat(EnlaceDeVideo.validar("javascript:alert(1)")).isEmpty();
        assertThat(EnlaceDeVideo.validar("https://otro-sitio.com/video.mp4")).isEmpty();
        assertThat(EnlaceDeVideo.validar("https://www.youtube.com/" + "a".repeat(300))).isEmpty();
    }
}
