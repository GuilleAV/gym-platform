package com.gimnasio.entrenamiento;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** ADR-0012 §5. Los mismos casos están en el front (enlace-de-video.spec.ts): las dos reglas tienen que coincidir. */
class EnlaceDeVideoTest {

    @ParameterizedTest
    @CsvSource({
            "https://www.youtube.com/watch?v=aB3dE5fG7hI, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://youtube.com/watch?t=10&v=aB3dE5fG7hI, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://m.youtube.com/watch?v=aB3dE5fG7hI, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://youtu.be/aB3dE5fG7hI, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://youtu.be/aB3dE5fG7hI?si=xyz, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://www.youtube.com/shorts/aB3dE5fG7hI, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://www.youtube.com/embed/aB3dE5fG7hI, https://www.youtube-nocookie.com/embed/aB3dE5fG7hI",
            "https://vimeo.com/76979871, https://player.vimeo.com/video/76979871?dnt=1",
            "https://player.vimeo.com/video/76979871, https://player.vimeo.com/video/76979871?dnt=1",
    })
    void reconoceLosVideosYDaLaDireccionSinCookies(String enlace, String incrustado) {
        assertThat(EnlaceDeVideo.incrustable(enlace)).contains(incrustado);
        assertThat(EnlaceDeVideo.validar(enlace)).contains(enlace);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://www.youtube.com/watch?v=aB3dE5fG7hI",       // sin https
            "https://youtube.com.malicioso.com/watch?v=aB3dE5fG7hI",
            "https://usuario@youtube.com/watch?v=aB3dE5fG7hI",
            "https://www.youtube.com:8443/watch?v=aB3dE5fG7hI",
            "https://otro-sitio.com/video.mp4",
            "https://www.youtube.com/@canal",                   // un canal, no un video
            "https://www.youtube.com/watch?v=corto",
            "https://www.youtube.com/results?search_query=sentadilla",
            "https://vimeo.com/canal/abc",
            "javascript:alert(1)",
    })
    void rechazaLoQueNoEsUnVideoDeYoutubeOVimeo(String enlace) {
        assertThat(EnlaceDeVideo.validar(enlace)).isEmpty();
        assertThat(EnlaceDeVideo.incrustable(enlace)).isEmpty();
    }

    @Test
    void vacioEsSinVideoYHayUnLargoMaximo() {
        assertThat(EnlaceDeVideo.validar(null)).contains("");
        assertThat(EnlaceDeVideo.validar("  ")).contains("");
        assertThat(EnlaceDeVideo.validar(" https://youtu.be/aB3dE5fG7hI ")).contains("https://youtu.be/aB3dE5fG7hI");
        assertThat(EnlaceDeVideo.validar("https://www.youtube.com/watch?v=aB3dE5fG7hI&x=" + "a".repeat(300))).isEmpty();
    }
}
