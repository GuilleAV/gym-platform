package com.gimnasio.multimedia;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Configuración de las fotos (ADR-0004).
 *
 * @param raiz              carpeta raíz de los archivos; adentro, una carpeta por gimnasio
 * @param cuotaPorGimnasio  tope de espacio por gimnasio (originales + versiones)
 * @param tamanioMaximo     tope de una foto subida
 * @param pixelesMaximos    tope de píxeles (ancho × alto), contra imágenes "bomba" que ocupan gigas al abrirse
 */
@ConfigurationProperties("gym.media")
public record PropiedadesMultimedia(Path raiz, DataSize cuotaPorGimnasio, DataSize tamanioMaximo, long pixelesMaximos) {
}
