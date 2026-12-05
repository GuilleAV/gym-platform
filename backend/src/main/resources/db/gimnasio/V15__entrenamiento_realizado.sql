-- =============================================================================
-- V15 — Lo que hace el alumno (ADR-0012 §4, RUT-03). Separado de lo indicado (RN-07): cambiar la rutina nunca
-- toca este historial, y este historial nunca toca la rutina.
-- =============================================================================

-- "Hoy entrené el Día A de la versión 3." Apunta a la versión publicada que el alumno tenía ese día.
CREATE TABLE sesion_entrenamiento (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id     BIGINT UNSIGNED NOT NULL,
    dia_id        BIGINT UNSIGNED NOT NULL,       -- un día de una versión PUBLICADA (o ANTERIOR, si se republicó)
    fecha         DATE            NOT NULL,       -- en la zona horaria del gimnasio (para el progreso por día)
    estado        VARCHAR(10)     NOT NULL DEFAULT 'EN_CURSO',   -- EN_CURSO | TERMINADA
    origen        VARCHAR(10)     NOT NULL DEFAULT 'APP',        -- APP | KIOSCO (F1-8)
    -- Bloqueo optimista: cada cambio suma 1. Quien escribe con un número viejo recibe 409 en vez de pisar.
    version       INT             NOT NULL DEFAULT 0,
    iniciada_en   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    terminada_en  DATETIME(6)     NULL,
    PRIMARY KEY (id),
    INDEX ix_sesion_alumno_fecha (alumno_id, fecha),
    CONSTRAINT fk_sesion_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_sesion_dia FOREIGN KEY (dia_id) REFERENCES rutina_dia (id),
    CONSTRAINT ck_sesion_estado CHECK (estado IN ('EN_CURSO', 'TERMINADA')),
    CONSTRAINT ck_sesion_origen CHECK (origen IN ('APP', 'KIOSCO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Cada serie que hizo: kilos y repeticiones (o segundos). Apunta al ejercicio de la versión (qué tenía indicado) y
-- al del catálogo (para ver el progreso de "Sentadilla con barra" aunque la rutina cambie).
CREATE TABLE serie_realizada (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    sesion_id           BIGINT UNSIGNED NOT NULL,
    rutina_ejercicio_id BIGINT UNSIGNED NOT NULL,
    ejercicio_id        BIGINT UNSIGNED NOT NULL,
    numero              SMALLINT        NOT NULL,
    repeticiones        SMALLINT        NULL,
    segundos            SMALLINT        NULL,
    peso                DECIMAL(6,2)    NULL,
    registrada_en       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_serie_realizada (sesion_id, rutina_ejercicio_id, numero),
    INDEX ix_serie_realizada_ejercicio (ejercicio_id),
    CONSTRAINT fk_serie_realizada_sesion FOREIGN KEY (sesion_id) REFERENCES sesion_entrenamiento (id) ON DELETE CASCADE,
    CONSTRAINT fk_serie_realizada_plan FOREIGN KEY (rutina_ejercicio_id) REFERENCES rutina_ejercicio (id),
    CONSTRAINT fk_serie_realizada_ejercicio FOREIGN KEY (ejercicio_id) REFERENCES ejercicio (id),
    CONSTRAINT ck_serie_realizada_numero CHECK (numero BETWEEN 1 AND 20),
    CONSTRAINT ck_serie_realizada_medida CHECK ((repeticiones IS NULL) <> (segundos IS NULL)),
    CONSTRAINT ck_serie_realizada_repeticiones CHECK (repeticiones IS NULL OR repeticiones BETWEEN 0 AND 500),
    CONSTRAINT ck_serie_realizada_segundos CHECK (segundos IS NULL OR segundos BETWEEN 0 AND 7200),
    CONSTRAINT ck_serie_realizada_peso CHECK (peso IS NULL OR peso BETWEEN 0 AND 999.99)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
