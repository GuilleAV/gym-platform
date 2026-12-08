package com.gimnasio.comercial;

/**
 * Cómo terminó una operación del módulo comercial. Los controladores lo traducen a HTTP:
 * OK → 201 o 204 · NO_EXISTE → 404 · INVALIDO → 400 · CONFLICTO → 409.
 *
 * @param id    el id creado, si corresponde
 * @param error el motivo, para INVALIDO y CONFLICTO (empieza con el campo: "desde: ...")
 */
public record Resultado(Estado estado, Long id, String error) {

    public enum Estado { OK, NO_EXISTE, INVALIDO, CONFLICTO }

    static Resultado ok(Long id) {
        return new Resultado(Estado.OK, id, null);
    }

    static Resultado noExiste() {
        return new Resultado(Estado.NO_EXISTE, null, null);
    }

    static Resultado invalido(String error) {
        return new Resultado(Estado.INVALIDO, null, error);
    }

    static Resultado conflicto(String error) {
        return new Resultado(Estado.CONFLICTO, null, error);
    }
}
