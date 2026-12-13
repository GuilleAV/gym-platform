package com.gimnasio.notificaciones;

import java.util.Objects;

/**
 * Un correo de texto a enviar.
 *
 * @param para   destinatario
 * @param asunto asunto
 * @param texto  cuerpo en texto plano (se lee bien en cualquier cliente y no lo marcan como spam por el HTML)
 * @param nombreRemitente el nombre que ve quien lo recibe en "De:" (el del gimnasio), o null para mostrar solo la
 *               dirección. Viaja <b>dentro</b> del correo porque el envío es en segundo plano, en otro hilo, donde ya
 *               no se sabe de qué gimnasio es el pedido (BUG-014).
 */
public record Correo(String para, String asunto, String texto, String nombreRemitente) {

    public Correo {
        Objects.requireNonNull(para, "para");
        Objects.requireNonNull(asunto, "asunto");
        Objects.requireNonNull(texto, "texto");
    }

    /** Un correo de la plataforma, sin nombre de gimnasio en el remitente. */
    public Correo(String para, String asunto, String texto) {
        this(para, asunto, texto, null);
    }

    /** Nunca imprimir el destinatario ni el cuerpo: pueden tener datos personales o un código de ingreso. */
    @Override
    public String toString() {
        return "Correo[asunto=" + asunto + "]";
    }
}
