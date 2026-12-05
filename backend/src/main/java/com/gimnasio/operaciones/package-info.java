/**
 * Módulo <b>operaciones</b>: lo que se hace al instalar o actualizar el sistema, no desde la web (ADR-0011).
 *
 * <p>Hoy: las tareas de consola ({@link com.gimnasio.operaciones.TareasDeConsola}) para migrar todas las bases y
 * crear la cuenta del superadmin. Usa a {@code plataforma} e {@code identidad} por sus puertas públicas; nadie
 * depende de este módulo.</p>
 */
package com.gimnasio.operaciones;
