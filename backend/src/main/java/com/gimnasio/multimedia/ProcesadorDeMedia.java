package com.gimnasio.multimedia;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.gimnasio.multimedia.imagen.ImagenInvalida;
import com.gimnasio.multimedia.imagen.ProcesadorDeImagenes;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;
import com.gimnasio.plataforma.GimnasioActual;
import com.gimnasio.plataforma.Gimnasios;

/**
 * El trabajador en segundo plano que procesa las fotos (ADR-0004 §5), <b>de a una por vez</b>: procesar fotos grandes
 * usa mucha memoria y CPU, y no queremos que diez subidas juntas dejen al servidor sin aire.
 *
 * <p><b>Cómo se entera de que hay trabajo:</b> al subir una foto, {@link #avisar} anota el gimnasio en una lista en
 * memoria, que se revisa cada segundo. Así no hace falta recorrer las bases de todos los gimnasios todo el tiempo. Por
 * si el servidor se reinició con fotos a medio procesar, cada 5 minutos hace una pasada por todos (el "barrido").</p>
 *
 * <p><b>Cómo evita procesar dos veces la misma foto:</b> la "reclama" con un UPDATE de PROCESANDO a EN_PROCESO; si dos
 * hilos lo intentan a la vez, MySQL deja ganar a uno solo.</p>
 */
@Component
public class ProcesadorDeMedia {

    private static final Logger LOG = LoggerFactory.getLogger(ProcesadorDeMedia.class);

    private final Set<Long> avisados = ConcurrentHashMap.newKeySet();
    private final Gimnasios gimnasios;
    private final BaseDelGimnasio base;
    private final AlmacenamientoArchivos almacenamiento;
    private final PropiedadesMultimedia propiedades;

    ProcesadorDeMedia(Gimnasios gimnasios, BaseDelGimnasio base, AlmacenamientoArchivos almacenamiento,
            PropiedadesMultimedia propiedades) {
        this.gimnasios = gimnasios;
        this.base = base;
        this.almacenamiento = almacenamiento;
        this.propiedades = propiedades;
    }

    /** Hay fotos nuevas en ese gimnasio. */
    public void avisar(long gimnasioId) {
        avisados.add(gimnasioId);
    }

    @Scheduled(fixedDelayString = "${gym.media.revision:PT1S}")
    void procesarAvisados() {
        for (Long gimnasioId : List.copyOf(avisados)) {
            avisados.remove(gimnasioId);
            procesarGimnasio(gimnasioId);
        }
    }

    /** Por si el servidor se reinició a mitad de camino: revisa todos los gimnasios. */
    @Scheduled(fixedDelayString = "${gym.media.barrido:PT5M}", initialDelayString = "${gym.media.barrido-inicial:PT30S}")
    void barrido() {
        gimnasios.idsActivos().forEach(this::avisar);
    }

    /** Procesa todas las fotos pendientes de un gimnasio, una por una. Público para los tests. */
    public void procesarGimnasio(long gimnasioId) {
        Optional<GimnasioActual> gimnasio = gimnasios.activoPorId(gimnasioId);
        if (gimnasio.isEmpty()) {
            return;
        }
        try {
            ContextoGimnasio.ejecutarPara(gimnasio.get(), () -> {
                // Las que quedaron EN_PROCESO hace mucho son de un reinicio a mitad de camino: vuelven a la cola.
                base.jdbc().update("UPDATE media SET estado = 'PROCESANDO' WHERE estado = 'EN_PROCESO'"
                        + " AND actualizado_en < NOW(6) - INTERVAL 10 MINUTE");
                for (Optional<Long> id = reclamar(); id.isPresent(); id = reclamar()) {
                    procesar(id.get());
                }
                return null;
            });
        } catch (Exception e) {
            LOG.warn("No se pudieron procesar las fotos del gimnasio {}: {}", gimnasioId, e.getClass().getSimpleName());
        }
    }

    private Optional<Long> reclamar() {
        List<Long> candidatas = base.jdbc().queryForList(
                "SELECT id FROM media WHERE estado = 'PROCESANDO' ORDER BY id LIMIT 1", Long.class);
        if (candidatas.isEmpty()) {
            return Optional.empty();
        }
        long id = candidatas.getFirst();
        boolean gane = base.jdbc().update("UPDATE media SET estado = 'EN_PROCESO' WHERE id = ? AND estado = 'PROCESANDO'", id) == 1;
        return gane ? Optional.of(id) : reclamar();
    }

    private void procesar(long id) throws IOException {
        var fila = base.jdbc().queryForMap("SELECT uuid, clave_entrante FROM media WHERE id = ?", id);
        String uuid = (String) fila.get("uuid");
        String entrante = (String) fila.get("clave_entrante");
        try {
            byte[] bytes;
            try (InputStream entrada = almacenamiento.leer(entrante)) {
                bytes = entrada.readAllBytes();
            }
            List<ProcesadorDeImagenes.ImagenCodificada> imagenes = ProcesadorDeImagenes.procesar(bytes, propiedades.pixelesMaximos());
            long total = 0;
            for (ProcesadorDeImagenes.ImagenCodificada imagen : imagenes) {
                String clave = ServicioMedia.carpeta(uuid) + "/" + imagen.nombre() + "." + imagen.extension();
                almacenamiento.guardar(clave, imagen.bytes());
                base.jdbc().update("""
                        INSERT INTO media_variante (media_id, nombre, clave, tipo_contenido, ancho, alto, bytes)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE clave = VALUES(clave), tipo_contenido = VALUES(tipo_contenido),
                            ancho = VALUES(ancho), alto = VALUES(alto), bytes = VALUES(bytes)""",
                        id, imagen.nombre(), clave, imagen.tipoContenido(), imagen.ancho(), imagen.alto(), imagen.bytes().length);
                total += imagen.bytes().length;
            }
            ProcesadorDeImagenes.ImagenCodificada original = imagenes.getFirst();
            base.jdbc().update("""
                    UPDATE media SET estado = 'LISTO', ancho = ?, alto = ?, bytes_totales = ?, clave_entrante = NULL, error = NULL
                    WHERE id = ?""", original.ancho(), original.alto(), total, id);
        } catch (ImagenInvalida e) {
            base.jdbc().update("UPDATE media SET estado = 'ERROR', error = ?, clave_entrante = NULL WHERE id = ?", e.getMessage(), id);
        } catch (RuntimeException | OutOfMemoryError e) {
            // Nunca el detalle interno al usuario ni datos personales al log: solo qué foto y qué tipo de error.
            LOG.warn("Falló el procesamiento de la foto {}: {}", uuid, e.getClass().getSimpleName());
            base.jdbc().update("UPDATE media SET estado = 'ERROR', error = 'No se pudo procesar la foto', clave_entrante = NULL"
                    + " WHERE id = ?", id);
        }
        almacenamiento.borrar(entrante); // lo subido ya no hace falta: se guardó la versión limpia
    }
}
