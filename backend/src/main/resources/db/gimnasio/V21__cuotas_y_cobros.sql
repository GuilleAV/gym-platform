-- =============================================================================
-- V21 — Cuotas, cuenta corriente, medios de pago, cobros, caja y bonificaciones (COM-03, ACC-04). ADR-0018 pasos 3 a 7.
-- =============================================================================

-- Parámetros por gimnasio (ADR-0018 §10). Se cambian desde la pantalla de configuración de cobros.
INSERT INTO configuracion_gimnasio (clave, valor) VALUES
    ('cuota.dia_generacion', '1'),
    ('cuota.dia_vencimiento', '10'),
    -- Tramos del recargo escalonado: "día:TIPO:valor" separados por ";". TIPO = PORCENTAJE | MONTO.
    ('cuota.recargo_tramos', '11:PORCENTAJE:10'),
    ('cuota.dia_corte_ingreso_tardio', '20'),
    -- ACC-04: ¿el kiosco frena la entrada a quien debe una cuota vencida? (después de la tolerancia en días)
    ('acceso.bloquear_por_deuda', 'false'),
    ('acceso.dias_tolerancia', '5');

-- El CARGO de un mes (o de un paquete). Cuota ≠ pago ≠ factura (RN-10): acá no hay plata, solo lo que se debe.
-- El monto base se COPIA del precio vigente el día que se genera: un aumento posterior no lo cambia.
-- Lo que falta pagar de cada cuota sale de la cuenta corriente (movimiento_cuenta), nunca de un campo de acá.
CREATE TABLE cuota (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id       BIGINT UNSIGNED NOT NULL,
    membresia_id    BIGINT UNSIGNED NOT NULL,
    plan_nombre     VARCHAR(80)     NOT NULL,      -- copiado: el recibo dice lo que se vendió aunque el plan cambie
    tipo            VARCHAR(10)     NOT NULL,      -- MENSUAL | PAQUETE
    periodo         CHAR(7)         NOT NULL,      -- 'AAAA-MM'
    monto_base      DECIMAL(12, 2)  NOT NULL,
    vence           DATE            NOT NULL,
    liquidada_ms    BIGINT          NULL,          -- cuándo se fijó el recargo (en el primer cobro): no se recalcula
    creada_en       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    -- Una sola cuota mensual por alumno y mes, aunque cambie de plan a mitad de mes (la base lo garantiza: el job
    -- puede correr veinte veces y no duplica).
    mensual_del_mes VARCHAR(40)     AS (IF(tipo = 'MENSUAL', CONCAT(alumno_id, ':', periodo), NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cuota_membresia_periodo (membresia_id, periodo),
    UNIQUE KEY uk_cuota_mensual_del_mes (mensual_del_mes),
    INDEX ix_cuota_alumno (alumno_id, vence),
    CONSTRAINT fk_cuota_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_cuota_membresia FOREIGN KEY (membresia_id) REFERENCES membresia (id),
    CONSTRAINT ck_cuota_tipo CHECK (tipo IN ('MENSUAL', 'PAQUETE')),
    CONSTRAINT ck_cuota_monto CHECK (monto_base > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Los medios de pago de cada gimnasio (ADR-0018 §8). Todos se registran a mano en esta etapa.
CREATE TABLE medio_pago (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    codigo              VARCHAR(20)     NOT NULL,
    nombre              VARCHAR(40)     NOT NULL,
    es_efectivo         BOOLEAN         NOT NULL DEFAULT FALSE,   -- entra en la caja del turno
    pide_referencia     BOOLEAN         NOT NULL DEFAULT FALSE,   -- número de operación (transferencia, Mercado Pago)
    pide_cupon          BOOLEAN         NOT NULL DEFAULT FALSE,   -- cupón y lote del posnet
    pide_cuotas         BOOLEAN         NOT NULL DEFAULT FALSE,   -- cuotas de la tarjeta de crédito
    recargo_porcentaje  DECIMAL(5, 2)   NOT NULL DEFAULT 0,       -- por pagar con este medio (ej. crédito)
    activo              BOOLEAN         NOT NULL DEFAULT TRUE,
    orden               SMALLINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_medio_codigo (codigo),
    CONSTRAINT ck_medio_recargo CHECK (recargo_porcentaje >= 0 AND recargo_porcentaje <= 100)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO medio_pago (codigo, nombre, es_efectivo, pide_referencia, pide_cupon, pide_cuotas, orden) VALUES
    ('EFECTIVO',      'Efectivo',              TRUE,  FALSE, FALSE, FALSE, 1),
    ('TRANSFERENCIA', 'Transferencia bancaria', FALSE, TRUE,  FALSE, FALSE, 2),
    ('MERCADO_PAGO',  'Mercado Pago',          FALSE, TRUE,  FALSE, FALSE, 3),
    ('DEBITO',        'Tarjeta de débito',     FALSE, FALSE, TRUE,  FALSE, 4),
    ('CREDITO',       'Tarjeta de crédito',    FALSE, FALSE, TRUE,  TRUE,  5);

-- Un turno de caja de una recepcionista: apertura, cierre y arqueo del efectivo (ADR-0018 §8).
CREATE TABLE caja_turno (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor           VARCHAR(60)     NOT NULL,      -- quién la abrió ('usuario:12')
    abierta_ms      BIGINT          NOT NULL,
    monto_inicial   DECIMAL(12, 2)  NOT NULL,
    cerrada_ms      BIGINT          NULL,
    monto_esperado  DECIMAL(12, 2)  NULL,          -- inicial + efectivo cobrado en el turno
    monto_contado   DECIMAL(12, 2)  NULL,          -- lo que contó al cerrar
    -- Una sola caja abierta por persona.
    abierta_de      VARCHAR(60)     AS (IF(cerrada_ms IS NULL, actor, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_caja_abierta (abierta_de),
    INDEX ix_caja_abierta (abierta_ms),
    CONSTRAINT ck_caja_inicial CHECK (monto_inicial >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Un cobro. No se borra ni se edita: se ANULA (y la anulación deja movimientos inversos en la cuenta corriente).
-- Nunca se guardan datos de tarjeta: solo cupón y lote del posnet (fuera del alcance de PCI-DSS).
CREATE TABLE pago (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id           BIGINT UNSIGNED NOT NULL,
    medio_pago_id       BIGINT UNSIGNED NOT NULL,
    monto               DECIMAL(12, 2)  NOT NULL,      -- lo que se recibió (con el recargo del medio, si hay)
    recargo_medio       DECIMAL(12, 2)  NOT NULL DEFAULT 0,
    fecha               DATE            NOT NULL,      -- fecha local del gimnasio
    cobrado_ms          BIGINT          NOT NULL,
    referencia          VARCHAR(60)     NULL,          -- número de operación
    cupon               VARCHAR(20)     NULL,
    lote                VARCHAR(20)     NULL,
    cuotas_tarjeta      TINYINT UNSIGNED NULL,
    caja_turno_id       BIGINT UNSIGNED NULL,          -- solo efectivo
    clave_idempotencia  CHAR(36)        NOT NULL,      -- la genera la pantalla: doble clic = un solo cobro
    registrado_por      VARCHAR(60)     NOT NULL,
    anulado_ms          BIGINT          NULL,
    anulado_por         VARCHAR(60)     NULL,
    motivo_anulacion    VARCHAR(200)    NULL,
    -- El mismo número de operación (o cupón y lote) no se carga dos veces en el mismo medio.
    comprobante_unico   VARCHAR(100)    AS (IF(anulado_ms IS NULL AND COALESCE(referencia, cupon) IS NOT NULL,
                                            CONCAT(medio_pago_id, ':', COALESCE(referencia, CONCAT(lote, '/', cupon))),
                                            NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pago_idempotencia (clave_idempotencia),
    UNIQUE KEY uk_pago_comprobante (comprobante_unico),
    INDEX ix_pago_alumno (alumno_id, fecha),
    INDEX ix_pago_turno (caja_turno_id),
    CONSTRAINT fk_pago_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_pago_medio FOREIGN KEY (medio_pago_id) REFERENCES medio_pago (id),
    CONSTRAINT fk_pago_turno FOREIGN KEY (caja_turno_id) REFERENCES caja_turno (id),
    CONSTRAINT ck_pago_monto CHECK (monto > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Bonificación manual para un período futuro ("el alumno vino a hablar"). ADR-0018 §6.
CREATE TABLE bonificacion (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id           BIGINT UNSIGNED NOT NULL,
    periodo             CHAR(7)         NOT NULL,
    tipo                VARCHAR(12)     NOT NULL,      -- PORCENTAJE | MONTO
    valor               DECIMAL(12, 2)  NOT NULL,
    motivo              VARCHAR(200)    NOT NULL,
    creada_por          VARCHAR(60)     NOT NULL,
    creada_en           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    aplicada_cuota_id   BIGINT UNSIGNED NULL,
    anulada_ms          BIGINT          NULL,
    PRIMARY KEY (id),
    INDEX ix_bonificacion_alumno (alumno_id, periodo),
    CONSTRAINT fk_bonificacion_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_bonificacion_cuota FOREIGN KEY (aplicada_cuota_id) REFERENCES cuota (id),
    CONSTRAINT ck_bonificacion_tipo CHECK (tipo IN ('PORCENTAJE', 'MONTO')),
    CONSTRAINT ck_bonificacion_valor CHECK (valor > 0 AND (tipo <> 'PORCENTAJE' OR valor <= 100))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- La CUENTA CORRIENTE: un libro que solo crece (ADR-0018 §7). El código nunca hace UPDATE ni DELETE acá: un error se
-- corrige con un movimiento inverso. El saldo es SUM(importe): + aumenta la deuda, − la reduce.
-- cuota_id: a qué cuota corresponde (cargo, recargo, bonificación, la parte de un pago imputada a ella). NULL = a
-- cuenta (saldo a favor, recargo del medio de pago). Así el saldo de una cuota es SUM(importe) WHERE cuota_id = ...
CREATE TABLE movimiento_cuenta (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id       BIGINT UNSIGNED NOT NULL,
    fecha           DATE            NOT NULL,
    tipo            VARCHAR(30)     NOT NULL,
    importe         DECIMAL(12, 2)  NOT NULL,
    cuota_id        BIGINT UNSIGNED NULL,
    pago_id         BIGINT UNSIGNED NULL,
    descripcion     VARCHAR(200)    NOT NULL,
    -- Los movimientos que pueden existir una sola vez por cuota ('CARGO:12', 'RECARGO:12', 'TARDIO:12').
    unico           VARCHAR(40)     NULL,
    creado_por      VARCHAR(60)     NOT NULL,
    creado_en       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_movimiento_unico (unico),
    INDEX ix_movimiento_alumno (alumno_id, fecha, id),
    INDEX ix_movimiento_cuota (cuota_id),
    INDEX ix_movimiento_pago (pago_id),
    CONSTRAINT fk_movimiento_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_movimiento_cuota FOREIGN KEY (cuota_id) REFERENCES cuota (id),
    CONSTRAINT fk_movimiento_pago FOREIGN KEY (pago_id) REFERENCES pago (id),
    CONSTRAINT ck_movimiento_importe CHECK (importe <> 0),
    CONSTRAINT ck_movimiento_tipo CHECK (tipo IN ('CARGO_CUOTA', 'BONIFICACION_INGRESO_TARDIO', 'BONIFICACION_MANUAL',
        'RECARGO_MORA', 'RECARGO_MEDIO', 'PAGO', 'PAGO_A_CUENTA', 'APLICACION_SALDO', 'ANULACION_PAGO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
