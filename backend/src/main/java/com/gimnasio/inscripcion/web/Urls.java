package com.gimnasio.inscripcion.web;

import jakarta.servlet.http.HttpServletRequest;

/** Direcciones para los enlaces de los correos. */
final class Urls {

    private Urls() {
    }

    /**
     * https://dominio-por-el-que-entró: ya fue validado como dominio registrado de ESTE gimnasio (si no, el
     * request no habría llegado acá). En desarrollo el proxy de Angular conserva el Host (changeOrigin: false).
     */
    static String base(HttpServletRequest request) {
        int puerto = request.getServerPort();
        boolean estandar = ("http".equals(request.getScheme()) && puerto == 80) || ("https".equals(request.getScheme()) && puerto == 443);
        return request.getScheme() + "://" + request.getServerName() + (estandar ? "" : ":" + puerto);
    }
}
