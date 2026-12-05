-- =============================================================================
-- V16 — Profesores: ficha (PRO-01) y postulación desde la web (UC-03, WEB-03). ADR-0013.
-- =============================================================================

-- La ficha del profesor. La CUENTA (correo, contraseña, rol PROFESOR) vive en usuario/usuario_rol; acá va lo
-- profesional. Se crea al aprobar una postulación, o la primera vez que se edita (profesores invitados desde
-- "Personal" antes de que existiera la ficha).
CREATE TABLE profesor (
    usuario_id      BIGINT UNSIGNED NOT NULL,
    celular         VARCHAR(20)     NULL,
    formacion       VARCHAR(1000)   NULL,      -- títulos, cursos, certificaciones
    especialidades  VARCHAR(300)    NULL,      -- "Musculación, funcional, pilates"
    presentacion    VARCHAR(1000)   NULL,      -- texto corto para los alumnos y la página pública
    visible_en_web  BOOLEAN         NOT NULL DEFAULT FALSE,   -- ¿aparece en la página pública? (lo decide el admin)
    actualizado_en  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (usuario_id),
    CONSTRAINT fk_profesor_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Lo que llega del formulario "Trabajá con nosotros". NO es un profesor ni una cuenta: recién al aprobarla se
-- invita a la persona al personal con el rol PROFESOR. Mismo recorrido que solicitud_inscripcion (V12):
--   SIN_CONFIRMAR → (confirma el correo) → PENDIENTE → (el administrador decide) → APROBADA | RECHAZADA
CREATE TABLE postulacion_profesor (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre           VARCHAR(80)     NOT NULL,
    apellido         VARCHAR(80)     NOT NULL,
    email            VARCHAR(254)    NOT NULL,     -- en minúsculas
    celular          VARCHAR(20)     NOT NULL,
    formacion        VARCHAR(1000)   NOT NULL,
    especialidades   VARCHAR(300)    NOT NULL,
    presentacion     VARCHAR(1000)   NULL,
    estado           VARCHAR(15)     NOT NULL,
    hash_token       CHAR(64)        NULL,         -- SHA-256 del enlace de confirmación; NULL una vez usado
    creada_ms        BIGINT          NOT NULL,     -- también marca el último correo de confirmación enviado
    expira_ms        BIGINT          NOT NULL,
    confirmada_ms    BIGINT          NULL,
    resuelta_por     BIGINT UNSIGNED NULL,
    resuelta_ms      BIGINT          NULL,
    motivo_rechazo   VARCHAR(500)    NULL,         -- interno: no se le manda al postulante
    -- Una sola postulación abierta por correo, garantizado por la base (igual que en V12).
    email_abierta    VARCHAR(254)    AS (IF(estado IN ('SIN_CONFIRMAR', 'PENDIENTE'), email, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_postulacion_token (hash_token),
    UNIQUE KEY uk_postulacion_email_abierta (email_abierta),
    INDEX ix_postulacion_estado (estado, creada_ms),
    CONSTRAINT fk_postulacion_resuelta FOREIGN KEY (resuelta_por) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT ck_postulacion_estado CHECK (estado IN ('SIN_CONFIRMAR', 'PENDIENTE', 'APROBADA', 'RECHAZADA'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
