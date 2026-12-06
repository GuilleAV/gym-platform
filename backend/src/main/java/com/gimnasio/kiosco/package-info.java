/**
 * Módulo <b>kiosco</b>: la tablet del gimnasio (RUT-05, RUT-06, ACC-01, UC-15/16/17, ADR-0016).
 *
 * <ul>
 *   <li>{@link com.gimnasio.kiosco.Terminales}: tablets enroladas con un código de un solo uso (token revocable).</li>
 *   <li>{@link com.gimnasio.kiosco.PinesDeKiosco}: el PIN de 6 dígitos de cada alumno, su alias y el bloqueo
 *       progresivo por alumno y por tablet.</li>
 *   <li>{@link com.gimnasio.kiosco.Asistencias}: "entré", el tablero de presentes y la salida.</li>
 *   <li>{@link com.gimnasio.kiosco.Autorizaciones}: lo que abre el PIN: 2 minutos sin uso, 15 en total.</li>
 * </ul>
 *
 * <p>La rutina y las series se registran con {@code entrenamiento.Entrenamientos}, el mismo código que usa el
 * celular: una sola lógica, dos pantallas.</p>
 */
package com.gimnasio.kiosco;
