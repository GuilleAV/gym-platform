package com.gimnasio.identidad;

/**
 * Un rol del gimnasio (ADR-0005).
 *
 * @param codigo identificador fijo que usa el código (ej. {@code RECEPCION})
 * @param nombre nombre visible y editable (ej. "Recepción / caja")
 * @param activo un rol desactivado no cuenta para nada (ni para la recepción ni, a futuro, para permisos)
 */
public record Rol(String codigo, String nombre, boolean activo) {
}
