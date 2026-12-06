-- =============================================================================
-- V17 — Kiosco (RUT-05, RUT-06, ACC-01, UC-15/16/17). ADR-0016.
-- Tiempos en milisegundos desde 1970 (UTC), como "sesion" e "intento_ingreso".
-- =============================================================================

-- Las tablets autorizadas. Se enrolan con un código de un solo uso; después usan un token largo (cookie
-- HttpOnly). De los dos se guarda solo el SHA-256: quien lea la base no puede hacerse pasar por una tablet.
CREATE TABLE terminal_kiosco (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre          VARCHAR(60)     NOT NULL,
    hash_codigo     CHAR(64)        NULL,       -- código de enrolamiento; NULL una vez usado
    codigo_vence_ms BIGINT          NULL,
    hash_token      CHAR(64)        NULL,       -- el de la tablet, una vez enrolada
    creada_por      BIGINT UNSIGNED NULL,
    creada_ms       BIGINT          NOT NULL,
    enrolada_ms     BIGINT          NULL,
    ultimo_uso_ms   BIGINT          NULL,
    revocada_ms     BIGINT          NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_terminal_codigo (hash_codigo),
    UNIQUE KEY uk_terminal_token (hash_token),
    CONSTRAINT fk_terminal_creada FOREIGN KEY (creada_por) REFERENCES usuario (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Lo del alumno en el kiosco: su PIN (Argon2, como las contraseñas), su alias y si acepta aparecer en el tablero.
CREATE TABLE alumno_kiosco (
    alumno_id       BIGINT UNSIGNED NOT NULL,
    hash_pin        VARCHAR(255)    NULL,
    alias           VARCHAR(20)     NULL,       -- lo que se ve en el tablero (lo elige el alumno)
    visible         BOOLEAN         NOT NULL DEFAULT FALSE,   -- consentimiento explícito para aparecer
    actualizado_en  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (alumno_id),
    CONSTRAINT fk_alumno_kiosco FOREIGN KEY (alumno_id) REFERENCES alumno (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Intentos de PIN fallidos, por alumno y por tablet (bloqueo progresivo). Como intento_ingreso (V3).
CREATE TABLE intento_pin (
    tipo               VARCHAR(10)     NOT NULL,   -- ALUMNO | TERMINAL
    clave              BIGINT UNSIGNED NOT NULL,   -- id del alumno o de la terminal
    fallos             INT UNSIGNED    NOT NULL,
    ultimo_fallo_ms    BIGINT          NOT NULL,
    bloqueado_hasta_ms BIGINT          NOT NULL DEFAULT 0,
    PRIMARY KEY (tipo, clave),
    CONSTRAINT ck_intento_pin_tipo CHECK (tipo IN ('ALUMNO', 'TERMINAL'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Asistencia (ACC-01): "entré". Una abierta por alumno y por día, garantizado por la base.
CREATE TABLE asistencia (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    alumno_id    BIGINT UNSIGNED NOT NULL,
    fecha        DATE            NOT NULL,       -- en la zona horaria del gimnasio
    entrada_ms   BIGINT          NOT NULL,
    salida_ms    BIGINT          NULL,
    salida_tipo  VARCHAR(12)     NULL,           -- MANUAL (comprobada) | AUTOMATICA (estimada, RN-08)
    terminal_id  BIGINT UNSIGNED NULL,
    abierta_de   BIGINT UNSIGNED AS (IF(salida_ms IS NULL, alumno_id, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_asistencia_abierta (abierta_de, fecha),
    INDEX ix_asistencia_fecha (fecha, entrada_ms),
    -- Sin CASCADE: MySQL no lo permite en la columna base de una columna generada (abierta_de). Los alumnos no se
    -- borran (la baja es lógica, ADR-0014), así que no hace falta.
    CONSTRAINT fk_asistencia_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id),
    CONSTRAINT fk_asistencia_terminal FOREIGN KEY (terminal_id) REFERENCES terminal_kiosco (id) ON DELETE SET NULL,
    CONSTRAINT ck_asistencia_salida CHECK (salida_tipo IS NULL OR salida_tipo IN ('MANUAL', 'AUTOMATICA'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- La autorización temporal que abre el PIN en una tablet: 2 minutos sin uso o 15 en total, lo que pase antes.
CREATE TABLE autorizacion_kiosco (
    hash_token   CHAR(64)        NOT NULL,
    alumno_id    BIGINT UNSIGNED NOT NULL,
    terminal_id  BIGINT UNSIGNED NOT NULL,
    creada_ms    BIGINT          NOT NULL,
    ultimo_uso_ms BIGINT         NOT NULL,
    PRIMARY KEY (hash_token),
    INDEX ix_autorizacion_creada (creada_ms),
    CONSTRAINT fk_autorizacion_alumno FOREIGN KEY (alumno_id) REFERENCES alumno (id) ON DELETE CASCADE,
    CONSTRAINT fk_autorizacion_terminal FOREIGN KEY (terminal_id) REFERENCES terminal_kiosco (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
