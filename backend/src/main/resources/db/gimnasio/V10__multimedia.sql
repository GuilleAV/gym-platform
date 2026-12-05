-- Fotos del gimnasio (ADR-0004, paso 4). En la base van CLAVES de archivo, nunca rutas del disco ni URLs: así se
-- puede mover todo a otro almacenamiento (S3) sin tocar las tablas.

CREATE TABLE media (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    -- Identificador público (va en las URLs). Aleatorio: no deja adivinar ni contar las fotos (con 1, 2, 3… sí).
    uuid             CHAR(36)        NOT NULL,
    tipo             VARCHAR(10)     NOT NULL DEFAULT 'IMAGEN',
    -- PUBLICA: la ve cualquiera que entre al dominio del gimnasio (página pública). PRIVADA: solo el personal.
    visibilidad      VARCHAR(10)     NOT NULL DEFAULT 'PUBLICA',
    -- PROCESANDO → EN_PROCESO → LISTO, o ERROR si la foto no se pudo procesar.
    estado           VARCHAR(12)     NOT NULL DEFAULT 'PROCESANDO',
    clave_entrante   VARCHAR(255)    NULL,       -- lo que se subió, hasta que se procesa (después se borra)
    formato_subido   VARCHAR(10)     NOT NULL,   -- detectado por los primeros bytes: JPEG, PNG o WEBP
    bytes_subidos    BIGINT UNSIGNED NOT NULL,
    sha256           CHAR(64)        NOT NULL,   -- huella del archivo subido (detectar duplicados, integridad)
    ancho            INT UNSIGNED    NULL,       -- de la original ya procesada
    alto             INT UNSIGNED    NULL,
    bytes_totales    BIGINT UNSIGNED NOT NULL DEFAULT 0,  -- original + versiones: para la cuota del gimnasio
    subido_por       BIGINT UNSIGNED NULL,
    error            VARCHAR(200)    NULL,       -- motivo para el usuario, sin detalles internos
    creado_en        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizado_en   DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_media_uuid (uuid),
    INDEX ix_media_estado (estado, id),
    CONSTRAINT ck_media_tipo CHECK (tipo IN ('IMAGEN')),
    CONSTRAINT ck_media_visibilidad CHECK (visibilidad IN ('PUBLICA', 'PRIVADA')),
    CONSTRAINT ck_media_estado CHECK (estado IN ('PROCESANDO', 'EN_PROCESO', 'LISTO', 'ERROR')),
    CONSTRAINT fk_media_subido_por FOREIGN KEY (subido_por) REFERENCES usuario (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- La original y sus versiones livianas (320, 800 y 1600 px).
CREATE TABLE media_variante (
    media_id       BIGINT UNSIGNED NOT NULL,
    nombre         VARCHAR(10)     NOT NULL,   -- original | 320 | 800 | 1600
    clave          VARCHAR(255)    NOT NULL,
    tipo_contenido VARCHAR(30)     NOT NULL,   -- image/jpeg o image/png
    ancho          INT UNSIGNED    NOT NULL,
    alto           INT UNSIGNED    NOT NULL,
    bytes          BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (media_id, nombre),
    CONSTRAINT fk_media_variante FOREIGN KEY (media_id) REFERENCES media (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Rol nuevo: quien cambia las fotos y los textos de la página pública del gimnasio, pero NO los colores ni el logo
-- (decisión del dueño, 05/12/2026). El administrador del gimnasio no toca la página: maneja el día a día.
-- Como los roles son datos (ADR-0005), aparece solo en "Personal" para invitarlo.
INSERT INTO rol (codigo, nombre) VALUES ('DISENADOR', 'Diseñador/a de la página');
