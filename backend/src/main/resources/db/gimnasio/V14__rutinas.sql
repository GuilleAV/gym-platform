-- =============================================================================
-- V14 — Rutinas versionadas (ADR-0012 §3, RUT-02).
-- =============================================================================

-- La rutina de un alumno. Su contenido vive en versiones.
CREATE TABLE rutina (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id      BIGINT UNSIGNED NOT NULL,
    nombre         VARCHAR(80)     NOT NULL,
    objetivo       VARCHAR(200)    NULL,
    estado         VARCHAR(10)     NOT NULL DEFAULT 'ACTIVA',   -- ACTIVA | ARCHIVADA (no se borra: tiene historial)
    creada_por     BIGINT UNSIGNED NULL,
    creada_en      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizada_en DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX ix_rutina_alumno (alumno_id, estado),
    CONSTRAINT fk_rutina_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_rutina_creada_por FOREIGN KEY (creada_por) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT ck_rutina_estado CHECK (estado IN ('ACTIVA', 'ARCHIVADA'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Cada versión: un BORRADOR que edita el profesor, la PUBLICADA (la que ve el alumno) y las ANTERIORES.
-- Una versión publicada no cambia nunca: así se sabe qué tenía indicado el alumno el día que entrenó.
CREATE TABLE rutina_version (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    rutina_id        BIGINT UNSIGNED NOT NULL,
    estado           VARCHAR(10)     NOT NULL,       -- BORRADOR | PUBLICADA | ANTERIOR
    numero           INT             NULL,           -- 1, 2, 3… al publicarse (el borrador no tiene número)
    vigente_desde    DATE            NULL,
    vigente_hasta    DATE            NULL,
    editada_por      BIGINT UNSIGNED NULL,
    publicada_por    BIGINT UNSIGNED NULL,
    publicada_en     DATETIME(6)     NULL,
    creada_en        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizada_en   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    -- Un solo borrador y una sola publicada por rutina, garantizado por la base (como la página pública).
    borrador_de      BIGINT UNSIGNED AS (IF(estado = 'BORRADOR', rutina_id, NULL)) STORED,
    publicada_de     BIGINT UNSIGNED AS (IF(estado = 'PUBLICADA', rutina_id, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rutina_version_numero (rutina_id, numero),
    UNIQUE KEY uk_rutina_version_borrador (borrador_de),
    UNIQUE KEY uk_rutina_version_publicada (publicada_de),
    CONSTRAINT fk_rutina_version_rutina FOREIGN KEY (rutina_id) REFERENCES rutina (id),
    CONSTRAINT fk_rutina_version_editada FOREIGN KEY (editada_por) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT fk_rutina_version_publicada FOREIGN KEY (publicada_por) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT ck_rutina_version_estado CHECK (estado IN ('BORRADOR', 'PUBLICADA', 'ANTERIOR')),
    CONSTRAINT ck_rutina_version_numero CHECK ((estado = 'BORRADOR') = (numero IS NULL)),
    CONSTRAINT ck_rutina_version_vigencia CHECK (vigente_hasta IS NULL OR vigente_desde IS NULL OR vigente_hasta >= vigente_desde)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Los días de una versión (Día A, Día B…). Se borran con su versión (solo se borran los del borrador al reescribirlo).
CREATE TABLE rutina_dia (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    version_id BIGINT UNSIGNED NOT NULL,
    orden      SMALLINT        NOT NULL,
    nombre     VARCHAR(40)     NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rutina_dia_orden (version_id, orden),
    CONSTRAINT fk_rutina_dia_version FOREIGN KEY (version_id) REFERENCES rutina_version (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Cada ejercicio de un día, en orden, con descanso, nota y un video que pisa el del ejercicio (para este alumno).
CREATE TABLE rutina_ejercicio (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    dia_id       BIGINT UNSIGNED NOT NULL,
    orden        SMALLINT        NOT NULL,
    ejercicio_id BIGINT UNSIGNED NOT NULL,
    descanso_seg SMALLINT        NULL,
    nota         VARCHAR(300)    NULL,
    video_url    VARCHAR(300)    NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rutina_ejercicio_orden (dia_id, orden),
    CONSTRAINT fk_rutina_ejercicio_dia FOREIGN KEY (dia_id) REFERENCES rutina_dia (id) ON DELETE CASCADE,
    CONSTRAINT fk_rutina_ejercicio_ejercicio FOREIGN KEY (ejercicio_id) REFERENCES ejercicio (id),
    CONSTRAINT ck_rutina_ejercicio_descanso CHECK (descanso_seg IS NULL OR descanso_seg BETWEEN 0 AND 900)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Lo que INDICA el profesor para cada serie. Lo que HACE el alumno va en otra tabla (V15): nunca se pisa (RN-07).
CREATE TABLE serie_planificada (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    rutina_ejercicio_id BIGINT UNSIGNED NOT NULL,
    numero              SMALLINT        NOT NULL,
    repeticiones        SMALLINT        NULL,      -- ejercicios medidos en repeticiones
    segundos            INT             NULL,      -- ejercicios medidos en tiempo
    peso_sugerido       DECIMAL(6,2)    NULL,      -- kilos exactos (22.50), nunca un double
    PRIMARY KEY (id),
    UNIQUE KEY uk_serie_planificada_numero (rutina_ejercicio_id, numero),
    CONSTRAINT fk_serie_planificada_ejercicio FOREIGN KEY (rutina_ejercicio_id) REFERENCES rutina_ejercicio (id) ON DELETE CASCADE,
    CONSTRAINT ck_serie_planificada_medida CHECK ((repeticiones IS NULL) <> (segundos IS NULL)),
    CONSTRAINT ck_serie_planificada_peso CHECK (peso_sugerido IS NULL OR peso_sugerido >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
