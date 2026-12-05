package com.gimnasio.multimedia;

import java.io.IOException;

import javax.imageio.ImageIO;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.gimnasio.multimedia.almacenamiento.DiscoLocalAlmacenamiento;

/** Arma el módulo de fotos: el almacenamiento y ImageIO. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PropiedadesMultimedia.class)
class MultimediaConfig {

    MultimediaConfig() {
        // Los plugins de TwelveMonkeys se registran solos, pero en un JAR de Spring Boot hay que pedirle a ImageIO que
        // los busque. Y sin caché en disco: ImageIO trabaja en memoria y no deja archivos temporales sueltos.
        ImageIO.scanForPlugins();
        ImageIO.setUseCache(false);
    }

    /** Hoy, el disco local (ADR-0004). Para pasar a S3: otra implementación de la interfaz, y listo. */
    @Bean
    AlmacenamientoArchivos almacenamientoArchivos(PropiedadesMultimedia propiedades) throws IOException {
        return new DiscoLocalAlmacenamiento(propiedades.raiz());
    }
}
