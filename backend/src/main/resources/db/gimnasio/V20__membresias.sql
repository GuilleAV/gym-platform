-- =============================================================================
-- V20 — Membresías: qué plan tiene cada alumno y desde cuándo (COM-01, RN-06). ADR-0018 paso 2.
-- =============================================================================

-- Une a un alumno con un plan desde una fecha. Del plan se COPIAN el tipo y las clases del paquete: si mañana el
-- gimnasio cambia el plan, lo que ya se le vendió a este alumno no cambia (RN-06). El precio NO se copia acá: la
-- cuota de cada mes toma el precio vigente del plan el día que se genera, y lo copia en la cuota (ADR-0018 §3).
--
--   MENSUAL  → abierta (hasta NULL) hasta que se da de baja o se cambia de plan. Un solo mensual a la vez.
--   PAQUETE  → vence sola (vence = desde + días del plan - 1). Se puede sumar a un mensual.
--
-- Una membresía terminada no se borra: es historia (de ella salen las cuotas). Solo se borra una que se anula
-- antes de empezar (nunca generó nada).
CREATE TABLE membresia (
    id              BIGINT UNSIGNED   NOT NULL AUTO_INCREMENT,
    alumno_id       BIGINT UNSIGNED   NOT NULL,
    plan_id         BIGINT UNSIGNED   NOT NULL,
    tipo            VARCHAR(10)       NOT NULL,      -- copiado del plan
    clases          SMALLINT UNSIGNED NULL,          -- solo PAQUETE: copiado del plan
    desde           DATE              NOT NULL,      -- fecha local del gimnasio
    vence           DATE              NULL,          -- solo PAQUETE
    hasta           DATE              NULL,          -- fin anticipado: baja, cambio de plan, cancelación
    motivo_fin      VARCHAR(200)      NULL,
    creada_por      VARCHAR(60)       NOT NULL,      -- mismo formato que auditoria.actor
    creada_en       DATETIME(6)       NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    terminada_por   VARCHAR(60)       NULL,
    terminada_en    DATETIME(6)       NULL,
    -- Respaldo en la base de "un solo mensual abierto por alumno". La regla completa (sin superposición de fechas,
    -- también con las que tienen fin) la aplica el servicio con la fila del alumno bloqueada.
    mensual_abierta BIGINT UNSIGNED   AS (IF(tipo = 'MENSUAL' AND hasta IS NULL, alumno_id, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_membresia_mensual_abierta (mensual_abierta),
    INDEX ix_membresia_alumno (alumno_id, desde),
    INDEX ix_membresia_plan (plan_id),
    -- Sin ON DELETE: un alumno o un plan con membresías no se borra (alumno se da de baja; plan se desactiva).
    CONSTRAINT fk_membresia_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_membresia_plan FOREIGN KEY (plan_id) REFERENCES plan (id),
    CONSTRAINT ck_membresia_tipo CHECK (tipo IN ('MENSUAL', 'PAQUETE')),
    CONSTRAINT ck_membresia_forma CHECK (
        (tipo = 'MENSUAL' AND clases IS NULL AND vence IS NULL)
        OR (tipo = 'PAQUETE' AND clases BETWEEN 1 AND 999 AND vence >= desde)),
    CONSTRAINT ck_membresia_hasta CHECK (hasta IS NULL OR hasta >= desde)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
