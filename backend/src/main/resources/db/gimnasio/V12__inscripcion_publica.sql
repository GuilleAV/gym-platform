-- =============================================================================
-- V12 — Inscripción pública desde la página del gimnasio (ADR-0010).
-- =============================================================================

-- Lo que llega del formulario de la web. NO es un alumno todavía: recién al aprobarla se crean el alumno, su
-- cuenta y la inscripción. Así el spam y los rechazos no ensucian la lista de alumnos ni ocupan un correo.
--   SIN_CONFIRMAR → (confirma el correo) → PENDIENTE → (la recepción decide) → APROBADA | RECHAZADA
CREATE TABLE solicitud_inscripcion (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre           VARCHAR(80)     NOT NULL,
    apellido         VARCHAR(80)     NOT NULL,
    email            VARCHAR(254)    NOT NULL,     -- en minúsculas
    celular          VARCHAR(20)     NOT NULL,
    fecha_nacimiento DATE            NOT NULL,
    estado           VARCHAR(15)     NOT NULL,
    hash_token       CHAR(64)        NULL,         -- SHA-256 del enlace de confirmación; NULL una vez usado
    creada_ms        BIGINT          NOT NULL,     -- también marca el último correo de confirmación enviado
    expira_ms        BIGINT          NOT NULL,     -- vencimiento del enlace de confirmación
    confirmada_ms    BIGINT          NULL,
    resuelta_por     BIGINT UNSIGNED NULL,
    resuelta_ms      BIGINT          NULL,
    motivo_rechazo   VARCHAR(500)    NULL,         -- interno: no se le manda al interesado (ADR-0007 §7)
    inscripcion_id   BIGINT UNSIGNED NULL,         -- la inscripción creada al aprobarla
    -- Una sola solicitud abierta por correo, garantizado por la base (aunque lleguen dos a la vez): la columna
    -- vale el correo mientras la solicitud está abierta y NULL después (un UNIQUE admite varios NULL).
    email_abierta    VARCHAR(254)    AS (IF(estado IN ('SIN_CONFIRMAR', 'PENDIENTE'), email, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_solicitud_token (hash_token),
    UNIQUE KEY uk_solicitud_email_abierta (email_abierta),
    INDEX ix_solicitud_estado (estado, creada_ms),
    CONSTRAINT fk_solicitud_resuelta FOREIGN KEY (resuelta_por) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT fk_solicitud_inscripcion FOREIGN KEY (inscripcion_id) REFERENCES inscripcion (id) ON DELETE SET NULL,
    CONSTRAINT ck_solicitud_estado CHECK (estado IN ('SIN_CONFIRMAR', 'PENDIENTE', 'APROBADA', 'RECHAZADA'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Envíos del formulario por IP (guardada como SHA-256), para el límite por hora. Se borra de a poco.
CREATE TABLE envio_formulario (
    id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ip_hash   CHAR(64)        NOT NULL,
    creado_ms BIGINT          NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_envio_formulario_ip (ip_hash, creado_ms),
    INDEX ix_envio_formulario_creado (creado_ms)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Desafíos de ALTCHA ya usados: cada uno sirve UNA vez (si no, un robot resolvería uno y lo repetiría mil veces).
-- La clave primaria hace que dos usos simultáneos del mismo desafío no puedan pasar los dos.
CREATE TABLE desafio_usado (
    firma     CHAR(64) NOT NULL,
    expira_ms BIGINT   NOT NULL,
    PRIMARY KEY (firma),
    INDEX ix_desafio_usado_expira (expira_ms)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
