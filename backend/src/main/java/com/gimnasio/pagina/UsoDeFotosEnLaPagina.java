package com.gimnasio.pagina;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.gimnasio.multimedia.UsoDeMedia;
import com.gimnasio.plataforma.BaseDelGimnasio;

import tools.jackson.databind.json.JsonMapper;

/**
 * Le avisa al módulo de fotos si una foto se usa en la página (en el borrador, en la publicada o como logo), para que
 * no se pueda borrar y deje un hueco en la página. Las versiones archivadas no cuentan: al restaurar una, se vuelve a
 * validar.
 *
 * <p>Es una clase aparte de {@link ServicioPagina} a propósito: el servicio usa al módulo de fotos, y si además fuera
 * esta implementación, Spring tendría un círculo al armar los objetos.</p>
 */
@Component
class UsoDeFotosEnLaPagina implements UsoDeMedia {

    private final BaseDelGimnasio base;
    private final JsonMapper json;

    UsoDeFotosEnLaPagina(BaseDelGimnasio base, JsonMapper json) {
        this.base = base;
        this.json = json;
    }

    @Override
    public Optional<String> dondeSeUsa(String uuid) {
        Integer comoLogo = base.jdbc().queryForObject("SELECT COUNT(*) FROM pagina_tema WHERE logo = ?", Integer.class, uuid);
        if (comoLogo != null && comoLogo > 0) {
            return Optional.of("la página (logo)");
        }
        List<String> contenidos = base.jdbc().queryForList(
                "SELECT contenido FROM pagina_version WHERE estado IN ('BORRADOR', 'PUBLICADA') ORDER BY estado", String.class);
        for (String crudo : contenidos) {
            Contenido contenido = json.readValue(crudo, Contenido.class);
            for (Bloque bloque : contenido.bloques()) {
                if (bloque.fotosUsadas().contains(uuid)) {
                    return Optional.of("la página (" + bloque.etiqueta() + ")");
                }
            }
        }
        return Optional.empty();
    }
}
