-- La página pública del gimnasio (ADR-0009).

-- El contenido: bloques en JSON. Siempre hay como mucho UN borrador y UNA publicada; las anteriores quedan archivadas
-- (el historial, para poder volver atrás).
CREATE TABLE pagina_version (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    estado        VARCHAR(10)     NOT NULL,
    contenido     JSON            NOT NULL,
    editado_por   VARCHAR(300)    NOT NULL,   -- actor de auditoría (usuario:7, superadmin:…)
    publicada_por VARCHAR(300)    NULL,
    publicada_en  DATETIME(6)     NULL,
    creado_en     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizado_en DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    -- Columna calculada: 'B' para el borrador, 'P' para la publicada y NULL para las archivadas. Con el UNIQUE, la base
    -- misma impide que haya dos borradores o dos publicadas (los NULL no chocan entre sí).
    unica         CHAR(1) AS (CASE estado WHEN 'BORRADOR' THEN 'B' WHEN 'PUBLICADA' THEN 'P' END) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pagina_version_unica (unica),
    INDEX ix_pagina_version_estado (estado, id),
    CONSTRAINT ck_pagina_version_estado CHECK (estado IN ('BORRADOR', 'PUBLICADA', 'ARCHIVADA'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- El tema: logo y colores. Una sola fila (CHECK id = 1). Solo lo cambia el superadmin.
CREATE TABLE pagina_tema (
    id               TINYINT UNSIGNED NOT NULL DEFAULT 1,
    logo             CHAR(36)         NULL,   -- uuid de una foto de la galería
    color_principal  CHAR(7)          NOT NULL DEFAULT '#1D4ED8',
    color_secundario CHAR(7)          NOT NULL DEFAULT '#F59E0B',
    actualizado_por  VARCHAR(300)     NULL,
    actualizado_en   DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT ck_pagina_tema_una_fila CHECK (id = 1),
    CONSTRAINT ck_pagina_tema_colores CHECK (color_principal REGEXP '^#[0-9A-F]{6}$' AND color_secundario REGEXP '^#[0-9A-F]{6}$')
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO pagina_tema (id) VALUES (1);
