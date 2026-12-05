package com.gimnasio.multimedia;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.multimedia.imagen.FormatoDeImagen;
import com.gimnasio.multimedia.imagen.ImagenInvalida;
import com.gimnasio.multimedia.imagen.ProcesadorDeImagenes;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

/**
 * Subir, listar, servir y borrar fotos del gimnasio actual (ADR-0004).
 *
 * <p>Subir hace solo los controles rápidos (formato, tamaño, píxeles, cuota), guarda el archivo tal cual y responde.
 * El trabajo pesado (girar, achicar, codificar) lo hace {@link ProcesadorDeMedia} en segundo plano.</p>
 */
@Service
public class ServicioMedia {

    public static final List<String> VARIANTES = List.of("original", "320", "800", "1600");

    /** Una foto, como la ve el administrador. */
    public record Media(String id, String estado, String visibilidad, Integer ancho, Integer alto, long bytesTotales,
            String error, String creadoEn) {
    }

    /** Lo necesario para servir una variante. */
    public record Archivo(String clave, String tipoContenido, long bytes, boolean publica) {
    }

    /** La foto se está usando (por ejemplo, en la página): no se puede borrar. */
    public static class MediaEnUso extends Exception {
        MediaEnUso(String donde) {
            super("La foto se usa en " + donde + ": sacala de ahí antes de borrarla");
        }
    }

    /** Se pasó del espacio que tiene el gimnasio. */
    public static class CuotaExcedida extends Exception {
        CuotaExcedida() {
            super("El gimnasio no tiene más espacio para fotos");
        }
    }

    private final BaseDelGimnasio base;
    private final AlmacenamientoArchivos almacenamiento;
    private final PropiedadesMultimedia propiedades;
    private final ProcesadorDeMedia procesador;
    private final Auditoria auditoria;
    private final List<UsoDeMedia> usos;

    ServicioMedia(BaseDelGimnasio base, AlmacenamientoArchivos almacenamiento, PropiedadesMultimedia propiedades,
            ProcesadorDeMedia procesador, Auditoria auditoria, List<UsoDeMedia> usos) {
        this.base = base;
        this.almacenamiento = almacenamiento;
        this.propiedades = propiedades;
        this.procesador = procesador;
        this.auditoria = auditoria;
        this.usos = List.copyOf(usos);
    }

    /** ¿Es una foto de ESTE gimnasio, lista y pública? (para poder usarla en la página pública) */
    public boolean esPublicaYLista(String uuid) {
        if (!esUuid(uuid)) {
            return false;
        }
        Integer n = base.jdbc().queryForObject(
                "SELECT COUNT(*) FROM media WHERE uuid = ? AND estado = 'LISTO' AND visibilidad = 'PUBLICA'", Integer.class, uuid);
        return n != null && n > 0;
    }

    /**
     * Recibe una foto y la deja en la cola de procesamiento.
     *
     * @return el id público (UUID) de la foto
     * @throws ImagenInvalida si no es JPEG, PNG o WebP, está dañada, es muy pesada o tiene demasiados píxeles
     * @throws CuotaExcedida  si el gimnasio no tiene más espacio
     */
    public String subir(byte[] bytes, boolean publica, Long usuarioId, String actor)
            throws ImagenInvalida, CuotaExcedida, IOException {
        if (bytes == null || bytes.length == 0) {
            throw new ImagenInvalida("El archivo está vacío");
        }
        if (bytes.length > propiedades.tamanioMaximo().toBytes()) {
            throw new ImagenInvalida("La foto pesa más de " + propiedades.tamanioMaximo().toMegabytes() + " MB");
        }
        FormatoDeImagen formato = FormatoDeImagen.detectar(bytes)
                .orElseThrow(() -> new ImagenInvalida("Formato no soportado: subí una foto JPG, PNG o WebP"));
        ProcesadorDeImagenes.Dimensiones dimensiones = ProcesadorDeImagenes.dimensiones(bytes);
        if ((long) dimensiones.ancho() * dimensiones.alto() > propiedades.pixelesMaximos()) {
            throw new ImagenInvalida("La foto tiene demasiados píxeles (máximo " + propiedades.pixelesMaximos() / 1_000_000 + " MP)");
        }
        if (espacioUsado() + bytes.length > propiedades.cuotaPorGimnasio().toBytes()) {
            throw new CuotaExcedida();
        }
        String uuid = UUID.randomUUID().toString();
        String clave = carpeta(uuid) + "/entrante." + formato.name().toLowerCase(java.util.Locale.ROOT);
        almacenamiento.guardar(clave, bytes);
        base.jdbc().update("""
                INSERT INTO media (uuid, visibilidad, clave_entrante, formato_subido, bytes_subidos, sha256, subido_por)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                uuid, publica ? "PUBLICA" : "PRIVADA", clave, formato.name(), bytes.length, sha256(bytes), usuarioId);
        auditoria.registrar(actor, "MEDIA_SUBIDA", "media", null, uuid);
        procesador.avisar(ContextoGimnasio.actual().id());
        return uuid;
    }

    /** Todas las fotos del gimnasio, la más nueva primero. */
    public List<Media> listar() {
        return base.jdbc().query("""
                SELECT uuid, estado, visibilidad, ancho, alto, bytes_totales, error, creado_en
                FROM media ORDER BY id DESC""", (fila, n) -> new Media(fila.getString("uuid"), fila.getString("estado"),
                fila.getString("visibilidad"), (Integer) fila.getObject("ancho", Integer.class),
                (Integer) fila.getObject("alto", Integer.class), fila.getLong("bytes_totales"), fila.getString("error"),
                fila.getTimestamp("creado_en").toInstant().toString()));
    }

    /** La variante pedida de una foto LISTA de este gimnasio, o vacío. */
    public Optional<Archivo> archivo(String uuid, String variante) {
        if (!VARIANTES.contains(variante) || !esUuid(uuid)) {
            return Optional.empty();
        }
        return base.jdbc().query("""
                SELECT v.clave, v.tipo_contenido, v.bytes, m.visibilidad
                FROM media m JOIN media_variante v ON v.media_id = m.id
                WHERE m.uuid = ? AND m.estado = 'LISTO' AND v.nombre = ?""",
                (fila, n) -> new Archivo(fila.getString("clave"), fila.getString("tipo_contenido"), fila.getLong("bytes"),
                        "PUBLICA".equals(fila.getString("visibilidad"))),
                uuid, variante).stream().findFirst();
    }

    public InputStream abrir(Archivo archivo) throws IOException {
        return almacenamiento.leer(archivo.clave());
    }

    /**
     * Borra la foto y sus archivos. Devuelve false si no existe en este gimnasio.
     *
     * @throws MediaEnUso si se está usando (por ejemplo, en la página pública)
     */
    public boolean borrar(String uuid, String actor) throws IOException, MediaEnUso {
        if (!esUuid(uuid)) {
            return false;
        }
        for (UsoDeMedia uso : usos) {
            Optional<String> donde = uso.dondeSeUsa(uuid);
            if (donde.isPresent()) {
                throw new MediaEnUso(donde.get());
            }
        }
        List<Long> ids = base.jdbc().queryForList("SELECT id FROM media WHERE uuid = ?", Long.class, uuid);
        if (ids.isEmpty()) {
            return false;
        }
        List<String> claves = base.jdbc().queryForList("""
                SELECT clave FROM media_variante WHERE media_id = ?
                UNION ALL SELECT clave_entrante FROM media WHERE id = ? AND clave_entrante IS NOT NULL""",
                String.class, ids.getFirst(), ids.getFirst());
        base.jdbc().update("DELETE FROM media WHERE id = ?", ids.getFirst()); // las variantes se van en cascada
        for (String clave : claves) {
            almacenamiento.borrar(clave); // primero la fila: si falla el disco, queda basura pero nunca un enlace roto
        }
        auditoria.registrar(actor, "MEDIA_BORRADA", "media", null, uuid);
        return true;
    }

    /** {@code gym_<id>/media/<uuid>}: siempre desde el gimnasio del contexto, nunca desde un dato del cliente. */
    static String carpeta(String uuid) {
        return "gym_%03d/media/%s".formatted(ContextoGimnasio.actual().id(), uuid);
    }

    private long espacioUsado() {
        Long usado = base.jdbc().queryForObject(
                "SELECT COALESCE(SUM(CASE WHEN estado = 'LISTO' THEN bytes_totales ELSE bytes_subidos END), 0) FROM media",
                Long.class);
        return usado == null ? 0 : usado;
    }

    private static boolean esUuid(String valor) {
        try {
            return valor != null && UUID.fromString(valor).toString().equals(valor);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
