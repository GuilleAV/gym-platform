-- Panel de la plataforma (ADR-0003 §1, con el ingreso del ADR-0008).
-- La cuenta del superadmin vive en el catálogo, no en la base de ningún gimnasio. Sus sesiones y sus intentos de
-- ingreso fallidos también: así nada del panel queda mezclado con los datos de un gimnasio.

CREATE TABLE usuario_plataforma (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    email          VARCHAR(254)    NOT NULL,   -- en minúsculas (lo normaliza la app)
    nombre         VARCHAR(150)    NOT NULL,
    hash_clave     VARCHAR(255)    NOT NULL,   -- Argon2id
    rol            VARCHAR(20)     NOT NULL DEFAULT 'SUPERADMIN',
    estado         VARCHAR(20)     NOT NULL DEFAULT 'ACTIVO',
    creado_en      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizado_en DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_usuario_plataforma_email (email),
    -- SOPORTE (ADR-0003 §4) se agrega recién cuando haya personal de soporte.
    CONSTRAINT ck_usuario_plataforma_rol CHECK (rol IN ('SUPERADMIN')),
    CONSTRAINT ck_usuario_plataforma_estado CHECK (estado IN ('ACTIVO', 'SUSPENDIDO')),
    -- Última defensa: la base rechaza cualquier "hash" que no sea Argon2id (por ejemplo, una clave en texto plano).
    CONSTRAINT ck_usuario_plataforma_hash CHECK (hash_clave LIKE '$argon2id$%')
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Spring Session JDBC: mismas tablas que en cada gimnasio (db/gimnasio/V2), para las sesiones del panel.
CREATE TABLE sesion (
    PRIMARY_ID            CHAR(36)     NOT NULL,
    SESSION_ID            CHAR(36)     NOT NULL,
    CREATION_TIME         BIGINT       NOT NULL,
    LAST_ACCESS_TIME      BIGINT       NOT NULL,
    MAX_INACTIVE_INTERVAL INT          NOT NULL,
    EXPIRY_TIME           BIGINT       NOT NULL,
    PRINCIPAL_NAME        VARCHAR(100) NULL,
    CONSTRAINT pk_sesion PRIMARY KEY (PRIMARY_ID)
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC;

CREATE UNIQUE INDEX ix_sesion_session_id ON sesion (SESSION_ID);
CREATE INDEX ix_sesion_expiry ON sesion (EXPIRY_TIME);
CREATE INDEX ix_sesion_principal ON sesion (PRINCIPAL_NAME);

CREATE TABLE sesion_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36)     NOT NULL,
    ATTRIBUTE_NAME     VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES    BLOB         NOT NULL,
    CONSTRAINT pk_sesion_attributes PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT fk_sesion_attributes FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES sesion (PRIMARY_ID) ON DELETE CASCADE
) ENGINE = InnoDB ROW_FORMAT = DYNAMIC;

-- Límite de intentos del ingreso al panel (mismo diseño que db/gimnasio/V3).
CREATE TABLE intento_ingreso (
    tipo               VARCHAR(10)     NOT NULL,   -- CUENTA | IP
    clave_hash         CHAR(64)        NOT NULL,   -- SHA-256 en hexadecimal del correo o la IP
    fallos             INT UNSIGNED    NOT NULL,
    ultimo_fallo_ms    BIGINT          NOT NULL,
    bloqueado_hasta_ms BIGINT          NOT NULL DEFAULT 0,
    PRIMARY KEY (tipo, clave_hash),
    INDEX ix_intento_ingreso_ultimo_fallo (ultimo_fallo_ms),
    CONSTRAINT ck_intento_ingreso_tipo CHECK (tipo IN ('CUENTA', 'IP'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
