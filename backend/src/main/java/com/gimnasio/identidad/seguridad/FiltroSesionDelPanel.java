package com.gimnasio.identidad.seguridad;

import java.io.IOException;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * En el panel, una sesión autenticada tiene que haber nacido en el panel (marca {@link #ATRIBUTO_PANEL}).
 *
 * <p>Es el equivalente de {@link FiltroGimnasioDeLaSesion} para el panel. Las sesiones del panel se guardan en el
 * catálogo y las de los gimnasios en sus bases, así que en la práctica no se pueden cruzar; este filtro es una
 * segunda capa por si algún día eso cambia (defensa en profundidad).</p>
 */
public class FiltroSesionDelPanel extends OncePerRequestFilter {

    public static final String ATRIBUTO_PANEL = "gym.panel";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain cadena)
            throws ServletException, IOException {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        HttpSession sesion = request.getSession(false);
        if (sesion != null && autenticacion != null && autenticacion.isAuthenticated()
                && !(autenticacion instanceof AnonymousAuthenticationToken)
                && !Boolean.TRUE.equals(sesion.getAttribute(ATRIBUTO_PANEL))) {
            sesion.invalidate();
            SecurityContextHolder.clearContext();
            RespuestasDeSeguridad.noAutorizado(response);
            return;
        }
        cadena.doFilter(request, response);
    }
}
