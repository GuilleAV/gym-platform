package com.gimnasio.plataforma;

import java.util.concurrent.Callable;

/**
 * "¿Este request es del panel de la plataforma?" (ADR-0003 §1).
 *
 * <p>El panel del superadmin se atiende en un dominio propio (por ejemplo {@code admin.localhost}), que no es de
 * ningún gimnasio. Ahí no hay {@link ContextoGimnasio}: hay "contexto de panel", y lo que se guarda (la sesión, los
 * intentos de ingreso, la cuenta del superadmin) va al catálogo {@code gym_platform}.</p>
 *
 * <p>Igual que {@link ContextoGimnasio}, usa {@link ScopedValue}: existe solo dentro del bloque y desaparece al
 * salir, incluso con una excepción. Solo lo fija el filtro de resolución según el dominio, nunca un dato del cliente.
 * Los dos contextos son excluyentes: un request es de un gimnasio o del panel, nunca de los dos.</p>
 */
public final class ContextoPanel {

    private static final ScopedValue<Boolean> PANEL = ScopedValue.newInstance();

    private ContextoPanel() {
    }

    /** ¿El request (o la tarea) actual es del panel de la plataforma? */
    public static boolean enPanel() {
        return PANEL.isBound();
    }

    /** Ejecuta {@code operacion} en el contexto del panel; al terminar, el contexto desaparece. */
    public static <T> T ejecutarEnPanel(Callable<T> operacion) throws Exception {
        if (ContextoGimnasio.siHay().isPresent()) {
            throw new IllegalStateException("Un request no puede ser de un gimnasio y del panel a la vez");
        }
        return ScopedValue.where(PANEL, Boolean.TRUE).call(operacion::call);
    }
}
