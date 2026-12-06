# ADR-0014: Gestión de alumnos y revisión final de fichas

- **Estado:** Aceptado (2026-12-05)
- **Decisores:** GuilleAV ("terminemos la Fase 1"), con propuesta técnica de Claude, tomada por defecto
- **Requisitos:** ALU-01 (ficha), INS-02 y INS-03 (doble aprobación, corrección o rechazo), UC-06
- **Se apoya en:** ADR-0007 (modos SIMPLE y COMPLETO), ADR-0010 (motivos internos)

## Decisión

### 1. Lista y ficha (`/alumnos`, `/alumnos/:id`)

- Para **ADMINISTRADOR y RECEPCION** (son los que atienden el mostrador).
- Búsqueda por nombre, apellido, correo, DNI o celular. Sin importar acentos ni mayúsculas (intercalación
  `ai_ci`); "Nombre Apellido" y "Apellido Nombre" encuentran a la misma persona. `%` y `_` se escapan.
- **Paginada de a 25** (con `LIMIT/OFFSET` y el total): un gimnasio con 2.000 alumnos no manda 2.000 filas.
- Se editan los datos personales y la ficha con las mismas validaciones que el mostrador. **El correo no**: está atado
  a la cuenta; cambiarlo necesita verificar el correo nuevo (pendiente).
- La edición queda en la auditoría **sin los datos** (son personales): solo quién y cuándo.

### 2. Baja (no se borra nada)

- Solo un alumno ACTIVO. Pasa a INACTIVO y su cuenta queda SUSPENDIDA; **se borran sus sesiones abiertas**, así una
  cookie vieja tampoco sirve.
- Se conserva todo: historial de entrenamiento, documentos aceptados (prueba legal) y auditoría.
- **Reactivar** lo vuelve a ACTIVO, con su cuenta.

### 3. Revisión final (modo COMPLETO)

En `/recepcion` aparece "Fichas para revisar" solo si hay alguna.

| Acción | Resultado | Qué le llega al alumno |
|---|---|---|
| Aprobar | Alumno y cuenta ACTIVOS, rol ALUMNO (lo asigna el sistema, INS-05) | Bienvenida |
| Pedir corrección | Vuelve a FICHA_PENDIENTE con un enlace nuevo (sin correo: se corrige en el mostrador) | **El motivo** (si no, no sabe qué arreglar) y el enlace |
| Rechazar | Inscripción RECHAZADA, alumno INACTIVO | Correo genérico: el motivo queda interno |

Cada acción bloquea la inscripción (`FOR UPDATE`): dos personas revisando a la vez no la resuelven dos veces.

## Pendiente (con umbral de revisión)

- **Cambiar el correo** de un alumno (con verificación): cuando lo pida el gimnasio.
- **Borrado definitivo a pedido del titular** (derecho de supresión, Ley 25.326): hoy la baja conserva los datos.
  ⚖️ Definir con un abogado qué se borra y qué se guarda por obligación, antes de usar el sistema con datos reales.
- Si la búsqueda con `LIKE '%…%'` se pone lenta (más de ~20.000 alumnos por gimnasio): índice de texto completo.
