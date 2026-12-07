-- =============================================================================
-- V19 — Planes y su historial de precios (COM-01, COM-02, UC-10, UC-11). ADR-0018.
-- =============================================================================

-- Lo que el gimnasio vende. Dos tipos:
--   MENSUAL  → se cobra una cuota por mes ("Libre", "Funcional 3 veces por semana").
--   PAQUETE  → se cobra una vez y da N clases para usar en M días ("Personalizado 8 clases").
-- El PRECIO no vive acá: vive en plan_precio, con fecha de vigencia, para que un aumento nunca cambie lo que ya
-- se cobró ni las cuotas ya emitidas (COM-02).
-- Un plan no se borra (lo van a referenciar membresías y cuotas): se desactiva y deja de ofrecerse.
CREATE TABLE plan (
    id              BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    nombre          VARCHAR(80)      NOT NULL,
    descripcion     VARCHAR(500)     NULL,
    tipo            VARCHAR(10)      NOT NULL,
    clases          SMALLINT UNSIGNED NULL,      -- solo PAQUETE: cuántas clases incluye
    vigencia_dias   SMALLINT UNSIGNED NULL,      -- solo PAQUETE: días para usarlas desde la compra
    activo          BOOLEAN          NOT NULL DEFAULT TRUE,
    creado_en       DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizado_en  DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    -- Dos planes ACTIVOS no pueden llamarse igual (sin distinguir mayúsculas ni tildes, por la collation).
    -- Los desactivados no cuentan: se puede crear un "Libre" nuevo después de desactivar el viejo.
    nombre_activo   VARCHAR(80)      AS (IF(activo, nombre, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_nombre_activo (nombre_activo),
    CONSTRAINT ck_plan_tipo CHECK (tipo IN ('MENSUAL', 'PAQUETE')),
    -- La forma de cada tipo, garantizada por la base y no solo por Java.
    CONSTRAINT ck_plan_forma CHECK (
        (tipo = 'MENSUAL' AND clases IS NULL AND vigencia_dias IS NULL)
        OR (tipo = 'PAQUETE' AND clases BETWEEN 1 AND 999 AND vigencia_dias BETWEEN 1 AND 3660))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- El historial de precios de cada plan. El precio de un plan en una fecha es el de la fila con la mayor
-- vigente_desde que no sea posterior a esa fecha. Reglas (las aplica el servicio, ADR-0018):
--   * vigente_desde nunca es anterior a "hoy" en la zona del gimnasio: no hay aumentos retroactivos.
--   * Un precio que todavía no empezó a regir se puede cancelar; uno que ya rige, nunca (es historia).
-- Dinero en DECIMAL(12,2): nunca FLOAT/DOUBLE (0.1 + 0.2 ≠ 0.3).
CREATE TABLE plan_precio (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    plan_id         BIGINT UNSIGNED NOT NULL,
    precio          DECIMAL(12, 2)  NOT NULL,
    vigente_desde   DATE            NOT NULL,      -- fecha local del gimnasio
    creado_por      VARCHAR(60)     NOT NULL,      -- mismo formato que auditoria.actor: 'usuario:12'
    creado_en       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    -- Un solo precio por día de inicio: dos "desde el 1/3" serían ambiguos.
    UNIQUE KEY uk_plan_precio_desde (plan_id, vigente_desde),
    CONSTRAINT fk_plan_precio_plan FOREIGN KEY (plan_id) REFERENCES plan (id) ON DELETE RESTRICT,
    CONSTRAINT ck_plan_precio_positivo CHECK (precio > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
