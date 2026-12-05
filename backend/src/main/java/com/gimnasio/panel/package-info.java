/**
 * Módulo <b>panel</b>: lo que hace el superadmin desde el panel de la plataforma (ADR-0003, paso 2).
 *
 * <p>Orquesta otros módulos sin conocer sus detalles: el alta del gimnasio la hace {@code plataforma}, la cuenta y
 * la invitación del primer administrador las hace {@code identidad}, y el correo lo manda {@code notificaciones}.
 * Ningún otro módulo depende de este: así el panel puede crecer (licencias, módulos, monitoreo) sin enredar al resto.</p>
 *
 * <p>Sus endpoints viven bajo {@code /api/panel/**}: solo existen en el dominio del panel y exigen el rol SUPERADMIN
 * (cadena de seguridad del panel, en {@code identidad.seguridad}).</p>
 */
package com.gimnasio.panel;
