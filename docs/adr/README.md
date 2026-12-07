# Architecture Decision Records (ADR)

Un ADR es un documento corto que registra **una** decisión de arquitectura: el contexto, qué se decidió, y sus consecuencias. Sirve para que dentro de un año sepas *por qué* el sistema es como es.

Formato: `NNNN-titulo-corto.md` (copiar `0000-plantilla.md`). Un ADR aceptado no se reescribe: si la decisión cambia, se crea uno nuevo que lo reemplaza. Estados: Propuesto → Aceptado → (Reemplazado por ADR-XXXX).

| ADR | Título | Estado |
|---|---|---|
| 0001 | Stack y versiones | Aceptado |
| 0002 | Sesiones, secretos y conexiones por tenant | Aceptado |
| 0003 | Superadministrador con acceso total y soporte acotado | Aceptado |
| 0004 | Almacenamiento y procesamiento de multimedia (disco del servidor) | Aceptado |
| 0005 | Roles como datos y MFA definido por rol (MFA reemplazado por 0008) | Aceptado |
| 0006 | Formas de ingreso (ingreso con código reemplazado por 0008) | Aceptado |
| 0007 | Inscripción de alumnos (mostrador primero, aprobación configurable) | Aceptado |
| 0008 | Ingreso con contraseña, sin MFA (reemplaza partes de 0003, 0005 y 0006) | Aceptado |
| 0009 | La página pública de cada gimnasio: bloques, tema, diseñadores y SSR | Aceptado |
| 0010 | Inscripción pública desde la página del gimnasio (ALTCHA, correo confirmado, bandeja) | Aceptado |
| 0011 | Operaciones y despliegue: Docker Compose, Caddy con HTTPS a pedido, migraciones como paso, backups y monitoreo | Aceptado |
| 0012 | Ejercicios, rutinas y registro de entrenamiento (lo indicado y lo realizado, separados) | Aceptado |
| 0013 | Profesores: ficha y postulación desde la web (aprobar = invitar al personal) | Aceptado |
| 0014 | Gestión de alumnos: lista paginada, baja sin borrar y revisión final de fichas | Aceptado |
| 0015 | La app instalable (PWA): manifiesto e íconos por gimnasio, service worker sin datos de la API | Aceptado |
| 0016 | El kiosco: tablet enrolada, PIN de 6 dígitos con bloqueo, tablero con alias y autorización temporal | Aceptado |
| 0017 | Sistema de diseño: tema por gimnasio con modo oscuro, marcos público e interno, inicio por rol y mapa muscular | Aceptado |
| 0018 | Cuotas, cuenta corriente y medios de pago (cuota el día 1, recargo escalonado, bonificaciones, todo manual) | Aceptado |
