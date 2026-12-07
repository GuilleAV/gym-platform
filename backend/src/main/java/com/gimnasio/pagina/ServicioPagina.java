package com.gimnasio.pagina;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import com.gimnasio.auditoria.Auditoria;
import com.gimnasio.multimedia.ServicioMedia;
import com.gimnasio.plataforma.BaseDelGimnasio;
import com.gimnasio.plataforma.ContextoGimnasio;

import tools.jackson.databind.json.JsonMapper;

/**
 * La página pública del gimnasio actual (ADR-0009): la publicada, el borrador, publicar, el historial y el tema.
 *
 * <p><b>La publicada se guarda en memoria</b>, una por gimnasio: es igual para todos los visitantes, así que mil visitas
 * cuestan casi lo mismo que una. Se renueva al publicar o al cambiar el tema. (Funciona porque hay una sola instancia
 * de la aplicación; ver el umbral del ADR-0004.)</p>
 */
@Service
public class ServicioPagina {

    /** Lo que ve el público. {@code publicada = false}: todavía no publicó nada (se muestra una portada mínima). */
    public record PaginaPublica(String gimnasio, Tema tema, List<Bloque> bloques, boolean publicada) {
    }

    /** Lo que edita el diseñador. {@code cambiosSinPublicar}: el borrador es distinto de lo publicado. */
    public record Borrador(Contenido contenido, boolean cambiosSinPublicar, String publicadaEn) {
    }

    /** Una versión publicada (la actual o una anterior). */
    public record Version(long id, String estado, String publicadaEn, String publicadaPor) {
    }

    /** Errores de validación ("bloques[1].titulo: obligatorio"). */
    public static class ContenidoInvalido extends Exception {
        private final List<String> errores;

        ContenidoInvalido(List<String> errores) {
            super("Contenido inválido");
            this.errores = List.copyOf(errores);
        }

        public List<String> errores() {
            return errores;
        }
    }

    /** No hay un borrador con cambios para publicar. */
    public static class SinCambios extends Exception {
        SinCambios() {
            super("No hay cambios para publicar");
        }
    }

    private final Map<Long, PaginaPublica> publicadas = new ConcurrentHashMap<>();
    private final BaseDelGimnasio base;
    private final ServicioMedia media;
    private final Auditoria auditoria;
    private final JsonMapper json;

    ServicioPagina(BaseDelGimnasio base, ServicioMedia media, Auditoria auditoria, JsonMapper json) {
        this.base = base;
        this.media = media;
        this.auditoria = auditoria;
        this.json = json;
    }

    // ---------------------------------------------------------------------------------------------- público

    /** La página publicada, solo con los bloques prendidos. Sale de memoria salvo la primera vez. */
    public PaginaPublica publicada() {
        return publicadas.computeIfAbsent(ContextoGimnasio.actual().id(), id -> {
            Tema tema = tema();
            Optional<Contenido> contenido = contenido("PUBLICADA");
            return new PaginaPublica(ContextoGimnasio.actual().nombre(), tema,
                    contenido.map(c -> c.soloVisibles().bloques()).orElse(List.of()), contenido.isPresent());
        });
    }

    // --------------------------------------------------------------------------------------------- edición

    /** El borrador; si no hay, una copia de lo publicado; si nunca se publicó, una portada inicial. */
    public Borrador borrador() {
        Optional<Contenido> borrador = contenido("BORRADOR");
        String publicadaEn = base.jdbc().queryForList(
                "SELECT DATE_FORMAT(publicada_en, '%Y-%m-%dT%H:%i:%sZ') FROM pagina_version WHERE estado = 'PUBLICADA'",
                String.class).stream().findFirst().orElse(null);
        if (borrador.isPresent()) {
            return new Borrador(borrador.get(), true, publicadaEn);
        }
        return new Borrador(contenido("PUBLICADA").orElseGet(this::plantillaInicial), false, publicadaEn);
    }

    /** Guarda el borrador (el público no ve nada hasta publicar). */
    public void guardarBorrador(Contenido contenido, String actor) throws ContenidoInvalido {
        validar(contenido);
        // Con el UNIQUE sobre la columna calculada, este INSERT choca con el borrador existente y lo actualiza:
        // crear o actualizar en una sola operación, sin carreras.
        base.jdbc().update("""
                INSERT INTO pagina_version (estado, contenido, editado_por) VALUES ('BORRADOR', ?, ?)
                ON DUPLICATE KEY UPDATE contenido = VALUES(contenido), editado_por = VALUES(editado_por)""",
                json.writeValueAsString(contenido), actor);
    }

    /**
     * Publica el borrador: la publicada pasa al historial y el borrador pasa a ser la publicada, en una transacción.
     * Se vuelve a validar (una foto pudo dejar de estar disponible desde que se guardó).
     */
    public void publicar(String actor) throws ContenidoInvalido, SinCambios {
        try {
            base.enTransaccion(() -> {
                List<String> crudos = base.jdbc().queryForList(
                        "SELECT contenido FROM pagina_version WHERE estado = 'BORRADOR' FOR UPDATE", String.class);
                if (crudos.isEmpty()) {
                    throw new Envuelta(new SinCambios());
                }
                try {
                    validar(json.readValue(crudos.getFirst(), Contenido.class));
                } catch (ContenidoInvalido e) {
                    throw new Envuelta(e);
                }
                base.jdbc().update("UPDATE pagina_version SET estado = 'ARCHIVADA' WHERE estado = 'PUBLICADA'");
                base.jdbc().update("""
                        UPDATE pagina_version SET estado = 'PUBLICADA', publicada_por = ?, publicada_en = NOW(6)
                        WHERE estado = 'BORRADOR'""", actor);
                auditoria.registrar(actor, "PAGINA_PUBLICADA", "pagina", null, null);
                return null;
            });
        } catch (Envuelta e) {
            if (e.getCause() instanceof SinCambios sinCambios) {
                throw sinCambios;
            }
            throw (ContenidoInvalido) e.getCause();
        }
        olvidarPublicada();
    }

    /** Las versiones publicadas, la más nueva primero (la actual y las anteriores). */
    public List<Version> versiones() {
        return base.jdbc().query("""
                SELECT id, estado, DATE_FORMAT(publicada_en, '%Y-%m-%dT%H:%i:%sZ') AS en, publicada_por
                FROM pagina_version WHERE estado IN ('PUBLICADA', 'ARCHIVADA') ORDER BY publicada_en DESC, id DESC LIMIT 30""",
                (fila, n) -> new Version(fila.getLong("id"), fila.getString("estado"), fila.getString("en"),
                        fila.getString("publicada_por")));
    }

    /**
     * Copia una versión anterior al borrador (no la publica: así se puede revisar antes). Devuelve false si no existe.
     */
    public boolean restaurar(long versionId, String actor) throws ContenidoInvalido {
        List<String> crudos = base.jdbc().queryForList(
                "SELECT contenido FROM pagina_version WHERE id = ? AND estado IN ('PUBLICADA', 'ARCHIVADA')", String.class, versionId);
        if (crudos.isEmpty()) {
            return false;
        }
        guardarBorrador(json.readValue(crudos.getFirst(), Contenido.class), actor);
        auditoria.registrar(actor, "PAGINA_VERSION_RESTAURADA", "pagina", versionId, null);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ tema

    public Tema tema() {
        return base.jdbc().queryForObject("SELECT logo, color_principal, color_secundario, modo FROM pagina_tema WHERE id = 1",
                (fila, n) -> new Tema(fila.getString("logo"), fila.getString("color_principal"), fila.getString("color_secundario"),
                        fila.getString("modo")));
    }

    /** Solo el superadmin (lo exige la seguridad). */
    public void guardarTema(Tema tema, String actor) throws ContenidoInvalido {
        List<String> errores = new ArrayList<>(tema.errores());
        if (errores.isEmpty() && tema.logo() != null && !media.esPublicaYLista(tema.logo())) {
            errores.add("logo: la foto no existe, no terminó de procesarse o es privada");
        }
        if (!errores.isEmpty()) {
            throw new ContenidoInvalido(errores);
        }
        base.jdbc().update("""
                UPDATE pagina_tema SET logo = ?, color_principal = ?, color_secundario = ?, modo = ?, actualizado_por = ? WHERE id = 1""",
                tema.logo(), tema.colorPrincipal(), tema.colorSecundario(), tema.modo(), actor);
        auditoria.registrar(actor, "PAGINA_TEMA_CAMBIADO", "pagina", null, null);
        olvidarPublicada();
    }

    // ------------------------------------------------------------------------------------------------ ayuda

    private void validar(Contenido contenido) throws ContenidoInvalido {
        List<String> errores = new ArrayList<>(contenido.errores());
        if (errores.isEmpty()) {
            for (String foto : contenido.fotos()) {
                if (!media.esPublicaYLista(foto)) {
                    errores.add("fotos: " + foto + " no existe en este gimnasio, no terminó de procesarse o es privada");
                }
            }
        }
        if (!errores.isEmpty()) {
            throw new ContenidoInvalido(errores);
        }
    }

    private Optional<Contenido> contenido(String estado) {
        return base.jdbc().queryForList("SELECT contenido FROM pagina_version WHERE estado = ?", String.class, estado)
                .stream().findFirst().map(crudo -> json.readValue(crudo, Contenido.class));
    }

    /** La primera página de un gimnasio: una portada con su nombre y el botón "Inscribite". */
    private Contenido plantillaInicial() {
        return new Contenido(List.of(new Bloque.Portada(true, ContextoGimnasio.actual().nombre(), null, "Inscribite", List.of())));
    }

    private void olvidarPublicada() {
        publicadas.remove(ContextoGimnasio.actual().id());
    }

    /** Para sacar una excepción con aviso (checked) de adentro de la transacción. */
    private static final class Envuelta extends RuntimeException {
        Envuelta(Exception causa) {
            super(causa);
        }
    }
}
