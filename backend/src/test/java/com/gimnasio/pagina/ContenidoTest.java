package com.gimnasio.pagina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Unitario: el contenido de la página, su validación y su JSON (ADR-0009). */
class ContenidoTest {

    private static final String FOTO = "0b6f2c1e-8d3a-4c4e-9f1a-2b3c4d5e6f70";
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void unContenidoCompletoEsValido() {
        Contenido contenido = new Contenido(List.of(
                new Bloque.Portada(true, "Gym Norte", "Entrená con nosotros", "Inscribite", List.of(FOTO)),
                new Bloque.QuienesSomos(true, null, "Somos un gimnasio de barrio.", null),
                new Bloque.Actividades(true, null, List.of(new Bloque.Actividades.Actividad("Funcional", null, FOTO))),
                new Bloque.Horarios(true, null, List.of(new Bloque.Horarios.Franja("Lunes a viernes", "7 a 23 h"))),
                new Bloque.Planes(true, null, List.of(new Bloque.Planes.Plan("Libre", "$25.000 por mes", null))),
                new Bloque.Profesores(true, null, List.of(new Bloque.Profesores.Profesor("Ana", "Crossfit", null))),
                new Bloque.Galeria(true, null, List.of(FOTO)),
                new Bloque.Contacto(true, null, "Av. Siempreviva 742", "+54 9 11 5555-1234", "@gymnorte", null)));

        assertThat(contenido.errores()).isEmpty();
        assertThat(contenido.fotos()).containsExactly(FOTO);
    }

    @Test
    void losErroresDicenEnQueBloqueYCampoEstan() {
        Contenido contenido = new Contenido(List.of(
                new Bloque.Portada(true, "", null, null, List.of()),
                new Bloque.Planes(true, null, List.of(new Bloque.Planes.Plan("Libre", null, null))),
                new Bloque.Contacto(true, null, null, "llamame", "https://instagram.com/x", null)));

        assertThat(contenido.errores()).containsExactly(
                "bloques[0].titulo: obligatorio",
                "bloques[1].items[0].precio: obligatorio",
                "bloques[2].whatsapp: solo números, con el código de país (ej. 5491155551234)",
                "bloques[2].instagram: el usuario de Instagram, sin @ ni enlaces");
    }

    @Test
    void controlaLargosCantidadesYFotos() {
        Contenido contenido = new Contenido(List.of(
                new Bloque.Portada(true, "x".repeat(81), null, null, List.of(FOTO, FOTO, FOTO, FOTO, FOTO, FOTO)),
                new Bloque.Galeria(true, null, List.of("no-es-un-id"))));

        assertThat(contenido.errores()).containsExactly(
                "bloques[0].titulo: hasta 80 caracteres",
                "bloques[0].fotos: hasta 5",
                "bloques[1].fotos[0]: foto inválida");
    }

    @Test
    void laPortadaTraeElCarruselAutomaticoConFundidoPorDefecto() throws Exception {
        // Una página guardada antes de existir las opciones del carrusel: toma los valores por defecto.
        Bloque viejo = json.readValue("{\"tipo\":\"PORTADA\",\"visible\":true,\"titulo\":\"DARE\",\"fotos\":[]}", Bloque.class);
        assertThat(viejo).isInstanceOfSatisfying(Bloque.Portada.class, p -> {
            assertThat(p.movimiento()).isEqualTo("AUTOMATICO");
            assertThat(p.efecto()).isEqualTo("FUNDIDO");
            assertThat(p.velocidad()).isEqualTo("NORMAL");
        });

        Bloque.Portada elegida = new Bloque.Portada(true, "Gym", null, null, List.of(), "manual", " deslizar ", "LENTA");
        assertThat(elegida.movimiento()).isEqualTo("MANUAL");
        assertThat(elegida.efecto()).isEqualTo("DESLIZAR");
        assertThat(new Contenido(List.of(elegida)).errores()).isEmpty();
    }

    @Test
    void elCarruselSoloAceptaLasOpcionesCerradas() {
        Contenido contenido = new Contenido(List.of(
                new Bloque.Portada(true, "Gym", null, null, List.of(), "SIEMPRE", "GIRAR", "TURBO")));
        assertThat(contenido.errores()).containsExactly(
                "bloques[0].movimiento: AUTOMATICO o MANUAL",
                "bloques[0].efecto: FUNDIDO o DESLIZAR",
                "bloques[0].velocidad: LENTA, NORMAL o RAPIDA");
    }

    @Test
    void unBloqueDeCadaTipo() {
        Contenido contenido = new Contenido(List.of(
                new Bloque.Galeria(true, null, List.of(FOTO)), new Bloque.Galeria(true, null, List.of(FOTO))));
        assertThat(contenido.errores()).containsExactly("bloques[1]: ya hay un bloque Galería (uno de cada tipo)");
    }

    @Test
    void elContactoNecesitaAlMenosUnDatoYNormalizaWhatsappEInstagram() {
        assertThat(new Contenido(List.of(new Bloque.Contacto(true, "Contacto", null, null, null, null))).errores())
                .containsExactly("bloques[0]: completá al menos un dato de contacto");
        Bloque.Contacto contacto = new Bloque.Contacto(true, null, null, "+54 9 11 5555-1234", "@gym.norte", null);
        assertThat(contacto.whatsapp()).isEqualTo("+5491155551234");
        assertThat(contacto.instagram()).isEqualTo("gym.norte");
    }

    @Test
    void elJsonLlevaElTipoYUnCampoDeMasSeDescartaAlGuardar() {
        String entrada = """
                {"bloques":[{"tipo":"PORTADA","visible":true,"titulo":"  Gym  ","fotos":[],
                             "html":"<script>alert(1)</script>"}]}""";
        Contenido contenido = json.readValue(entrada, Contenido.class);
        String guardado = json.writeValueAsString(contenido);

        assertThat(contenido.bloques().getFirst()).isInstanceOf(Bloque.Portada.class);
        assertThat(((Bloque.Portada) contenido.bloques().getFirst()).titulo()).isEqualTo("Gym");
        assertThat(guardado).contains("\"tipo\":\"PORTADA\"").doesNotContain("html", "script");
        assertThat(json.readValue(guardado, Contenido.class)).isEqualTo(contenido);
    }

    @Test
    void unTipoDeBloqueQueNoExisteSeRechaza() {
        assertThatThrownBy(() -> json.readValue("{\"bloques\":[{\"tipo\":\"IFRAME\",\"url\":\"https://x\"}]}", Contenido.class))
                .isInstanceOf(JacksonException.class);
    }

    @Test
    void soloVisiblesDejaAfueraLosApagados() {
        Contenido contenido = new Contenido(List.of(
                new Bloque.Portada(true, "Gym", null, null, List.of()),
                new Bloque.Galeria(false, null, List.of(FOTO))));
        assertThat(contenido.soloVisibles().bloques()).hasSize(1);
    }

    @Test
    void elTemaValidaLosColores() {
        assertThat(new Tema(null, "#1d4ed8", "#F59E0B").errores()).isEmpty();
        assertThat(new Tema(null, "#1d4ed8", "#F59E0B").colorPrincipal()).isEqualTo("#1D4ED8");
        assertThat(new Tema(null, "azul", "#FFF").errores())
                .containsExactly("colorPrincipal: un color como #1D4ED8", "colorSecundario: un color como #F59E0B");
        assertThat(new Tema("no-es-id", "#000000", "#FFFFFF").errores()).containsExactly("logo: foto inválida");
    }

    @Test
    void elTemaTieneModoClaroPorDefectoYSoloAceptaClaroUOscuro() {
        assertThat(new Tema(null, "#1D4ED8", "#F59E0B").modo()).as("los temas viejos siguen claros").isEqualTo("CLARO");
        assertThat(new Tema(null, "#96F500", "#FFFFFF", null).modo()).isEqualTo("CLARO");
        assertThat(new Tema(null, "#96F500", "#FFFFFF", " oscuro ").modo()).isEqualTo("OSCURO");
        assertThat(new Tema(null, "#96F500", "#FFFFFF", "OSCURO").errores()).isEmpty();
        assertThat(new Tema(null, "#96F500", "#FFFFFF", "NEON").errores()).containsExactly("modo: CLARO u OSCURO");
    }
}
