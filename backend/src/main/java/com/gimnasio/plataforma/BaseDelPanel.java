package com.gimnasio.plataforma;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Acceso al catálogo ({@code gym_platform}) para lo que pertenece al panel: la cuenta del superadmin, sus sesiones y
 * sus intentos de ingreso.
 *
 * <p>Es el equivalente de {@link BaseDelGimnasio} para el panel, y con la misma regla de "ante la duda, denegar":
 * fuera del contexto del panel, falla. Así un error de programación no puede, por ejemplo, contar los intentos de
 * ingreso de un alumno en la tabla del superadmin.</p>
 */
@Component
public class BaseDelPanel {

    private final JdbcTemplate catalogo;

    BaseDelPanel(JdbcTemplate catalogo) {
        this.catalogo = catalogo;
    }

    public JdbcTemplate jdbc() {
        if (!ContextoPanel.enPanel()) {
            throw new IllegalStateException("No hay contexto de panel: operación denegada");
        }
        return catalogo;
    }
}
