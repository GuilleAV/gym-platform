# ADR-0018: Cuotas, cuenta corriente y medios de pago

- **Estado:** Aceptado
- **Fecha:** 2026-12-07
- **Decisores:** dueño del proyecto (GuilleAV), con propuesta técnica de Claude
- **Requisitos:** COM-01 a COM-03, ACC-04, UC-10 a UC-12, RN-06, RN-10, RN-11. COM-04 y UC-13 (integración con
  Mercado Pago) quedan **postergados**.
- **Alcance:** Fase 2 "hasta pagos". Agenda, grupos y notificaciones quedan para después.

## Contexto

La especificación pone cuotas, deuda y pagos en la Fase 2, pero el check-in de la Fase 1 necesita saber si el
alumno debe (inconsistencia 🔴 2.1 de la revisión v2). El piloto hoy cobra con planilla de papel. El dueño del
producto definió las reglas de cobro del gimnasio el 07/12/2026.

## Decisión

### 1. Orden de construcción

1. Planes con historial de precios (COM-01, COM-02).
2. Membresía (alumno ↔ plan desde una fecha).
3. Generación de cuotas y control de asistencias.
4. Medios de pago y cobro manual (todos los medios, Mercado Pago incluido).
5. Liquidación (bonificaciones y recargos) y recibo.
6. Caja de recepción.
7. Regla de deuda en el check-in (ACC-04).

**Sin integración con Mercado Pago en esta etapa:** no hay preferencias, webhooks ni conciliación automática.

### 2. Planes y precios

- Un plan es `MENSUAL` (cuota por mes) o `PAQUETE` (N clases para usar en M días, se cobra una vez).
- El precio vive en un **historial con fecha de vigencia**: el precio en una fecha es el del tramo con la mayor
  `vigente_desde` que no sea posterior a esa fecha.
- **No hay aumentos retroactivos:** un precio nuevo empieza hoy o después (fecha local del gimnasio). Única
  excepción: el **primer** precio de un plan nuevo puede regir desde el primero del mes (no hay cuotas que cambiar, y
  permite cargar a quien empezó a entrenar antes de que el plan existiera en el sistema).
- Un precio que todavía no rige se puede cancelar; uno que ya rige es historia. Un plan nunca queda sin precio.
- Tipo, clases y vigencia no se editan después de crear el plan: para cambiar las condiciones se crea otro plan y
  se desactiva el viejo (RN-06). Un plan no se borra: se desactiva.
- Ver: ADMINISTRADOR y RECEPCION. Cambiar: solo ADMINISTRADOR.

### 2b. Membresías (alumno ↔ plan)

- Del plan se copian el tipo y las clases del paquete (RN-06). El precio no: lo toma cada cuota al generarse.
- **Un solo plan mensual a la vez** (sin superposición de fechas). "Cambiar de plan" cierra el actual el día anterior
  y abre el nuevo en una transacción. Los **paquetes se suman** y vencen solos (`desde + días - 1`).
- Fechas: desde el primero del mes actual hasta 90 días adelante. El plan tiene que estar activo y tener precio en esa
  fecha. A un alumno dado de baja no se le asigna nada.
- Terminar: la vigente termina en la fecha indicada (por defecto hoy); la que todavía no empezó se anula (se borra,
  nunca rigió).
- **Dar de baja a un alumno cierra su mensual hoy** y anula lo programado, en la misma transacción.
- Concurrencia: se bloquea la fila del alumno (`SELECT ... FOR UPDATE`) antes de decidir; la base respalda "un solo
  mensual abierto" con una columna generada única.
- Lo asignan ADMINISTRADOR y RECEPCION desde la ficha del alumno.

### 3. Generación de la cuota

- **El día de generación (por defecto el 1) se crea la cuota del mes para todas las membresías activas**, con el
  monto base del plan vigente ese día (que se copia en la cuota: un aumento posterior no la cambia).
- Lo hace un job diario de madrugada que recorre los gimnasios activos (si el servidor estuvo apagado el día 1, al
  día siguiente genera las que faltan). Idempotencia garantizada por `UNIQUE (membresia_id, periodo)`.
- Los paquetes de clases generan **un solo cargo** al momento de la venta.

### 4. Control de asistencias

- Cada check-in válido (QR dinámico, PIN de kiosco o carga manual de recepción) queda registrado. Abrir la app no
  cuenta (ACC-01); un check-in rechazado tampoco.
- Las asistencias alimentan la regla de recargo, la de ingreso tardío y el reporte de asistencias.

### 5. Liquidación al momento de pagar

Cuando el alumno paga, el sistema calcula y le muestra el desglose: **base − bonificaciones + recargo = total**.
Las reglas se aplican en este orden:

1. **Ingreso tardío (solo alumnos nuevos):** si es la **primera membresía** del alumno y su primera asistencia cae a
   partir del día de corte, ese mes se bonifica al 100 % y empieza a pagar desde el mes siguiente.
2. **Bonificaciones manuales pendientes** (punto 6) para ese período.
3. **Recargo escalonado:** solo si se cumplen las dos condiciones: la fecha de pago es posterior al vencimiento **y**
   el alumno tuvo asistencias entre el vencimiento y la fecha de pago. Tramos configurables, por ejemplo
   "desde el día 11, 10 %" y "desde el día 20, 20 %"; cada tramo en porcentaje o monto fijo.

**Una cuota pagada queda cerrada.** No se recalcula nada después, haya ido una vez o ninguna.

### 6. Bonificación manual

- Para casos como "el alumno vino a hablar": quien tenga el permiso `cuota.bonificar` registra una bonificación
  **para un período futuro** del alumno (normalmente el mes siguiente): porcentaje o monto, **motivo obligatorio**.
- Se aplica sola cuando se liquida la cuota de ese período. Si la cuota de ese período está pagada, no se puede
  cargar. Puede anularse mientras no se haya aplicado. Todo queda auditado.

### 7. Cuenta corriente del alumno

- Tabla `movimiento_cuenta`, **append-only** (sin `UPDATE` ni `DELETE`). El saldo es `SUM(importe)`.
- Importe con signo: + aumenta la deuda, − la reduce. En pantalla, Debe / Haber con saldo acumulado
  (`SUM() OVER (ORDER BY fecha, id)`).
- Tipos: `CARGO_CUOTA`, `CARGO_PAQUETE`, `PAGO`, `ANULACION_PAGO`, `BONIFICACION_INGRESO_TARDIO`,
  `BONIFICACION_MANUAL`, `RECARGO_MORA`, `AJUSTE_DEBITO`, `AJUSTE_CREDITO`.
- Cada movimiento referencia su origen con `UNIQUE (origen_tipo, origen_id, tipo)`. Solo los servicios de negocio
  escriben, **en la misma transacción** que el hecho que lo origina.
- Invariante con test: deuda pendiente por cuota (desde `pago_aplicacion`) − saldo a favor = saldo del libro.
- **Umbral de revisión:** sin saldo guardado mientras no haga falta. Si un gimnasio supera unos 500.000 movimientos,
  se agrega `cuenta_saldo` actualizada en la misma transacción con `SELECT ... FOR UPDATE`.

### 8. Medios de pago

- Catálogo por gimnasio (`medio_pago`): código, nombre, `requiere_referencia`, `requiere_comprobante`,
  `recargo_porcentaje` (0 por defecto), `activo`, `orden`.
- **Todos se registran a mano**: la recepción carga el pago cuando ya vio que la plata llegó. Sin estados pendientes.

  | Medio | Datos al cobrar |
  |---|---|
  | Efectivo | Ninguno. Entra en la caja del turno |
  | Transferencia bancaria | Número de operación |
  | Débito (posnet) | Cupón y lote |
  | Crédito (posnet) | Cupón, lote y cantidad de cuotas |
  | Mercado Pago (QR, link o transferencia) | Número de operación de Mercado Pago |

- Interfaz `ProcesadorPago` (Strategy). Hoy solo `ProcesadorManual`; la integración con Mercado Pago será otro
  adaptador (RN-11). El número de operación cargado a mano es el mismo dato que dará el webhook.
- **Caja por turno de recepcionista:** apertura, cierre y arqueo del efectivo.

### 9. Reglas no negociables

- Dinero en `DECIMAL(12,2)` / `BigDecimal`, nunca `double`. Hasta 2 decimales: se valida, no se deja redondear a MySQL.
- Un pago no se borra ni se edita: se **anula** con movimiento inverso, motivo y usuario.
- Pago ≠ cuota ≠ factura (RN-10). `pago_aplicacion` imputa pagos a cuotas (por defecto, la más vieja primero).
- Nunca datos de tarjeta (solo cupón y lote del posnet): fuera del alcance de PCI-DSS.
- Cada cobro lleva una clave de idempotencia generada en el front. El número de operación es único por medio de pago.

### 10. Parámetros configurables por gimnasio

| Clave | Por defecto |
|---|---|
| `cuota.dia_generacion` | 1 |
| `cuota.dia_vencimiento` | 10 |
| `cuota.recargo_tramos` | `[{desde: 11, tipo: PORCENTAJE, valor: 10}]` |
| `cuota.dia_corte_ingreso_tardio` | 20 (0 = la regla no se usa) |
| `medio_pago.*` | Catálogo de la sección 8 |

## Implementación

| Paso | Contenido | PR |
|---|---|---|
| 1A | Planes e historial de precios, backend: gimnasio V19 (`plan`, `plan_precio`), módulo `comercial` (`Planes`, `HistorialDePrecios`), `/api/planes` | PR #60 |
| 1B | Pantalla `/planes` para el administrador | PR #61 |
| 2 | Membresías: gimnasio V20 (`membresia`), `Membresias`, `Periodo`, sección "Plan" en la ficha del alumno | PR #62 |
| 3 a 7 | Cuotas, cuenta corriente, cobros, bonificaciones, caja y deuda: gimnasio V21, pantallas (cuenta en la ficha, /caja, /cobros) y datos de demo | PR #63 |

## Consecuencias

- La regla de deuda del check-in (ACC-04) tiene datos desde la Fase 2, sin hacer el trabajo dos veces.
- El gimnasio cambia vencimiento, recargos y corte sin tocar código.
- Sin dependencia de terceros ni de webhooks en esta etapa: menos riesgo para el piloto.
- El libro append-only da trazabilidad de cada peso, a costa de no poder "corregir" un movimiento: todo error se
  arregla con un movimiento inverso.
- El cierre fiscal (ARCA) sigue desacoplado: nada de esto emite comprobantes.
