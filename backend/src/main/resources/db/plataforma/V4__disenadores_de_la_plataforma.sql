-- Diseñadores de la plataforma (ADR-0009 §5): cuentas del panel que diseñan la página de los gimnasios que el
-- superadmin les asigna. Entran por invitación y eligen su contraseña, como el personal de un gimnasio.

ALTER TABLE usuario_plataforma
    DROP CHECK ck_usuario_plataforma_rol,
    DROP CHECK ck_usuario_plataforma_estado,
    DROP CHECK ck_usuario_plataforma_hash,
    MODIFY hash_clave VARCHAR(255) NULL;   -- NULL mientras está invitado y todavía no eligió su contraseña

ALTER TABLE usuario_plataforma
    ADD CONSTRAINT ck_usuario_plataforma_rol CHECK (rol IN ('SUPERADMIN', 'DISENADOR')),
    ADD CONSTRAINT ck_usuario_plataforma_estado CHECK (estado IN ('INVITADO', 'ACTIVO', 'SUSPENDIDO')),
    ADD CONSTRAINT ck_usuario_plataforma_hash CHECK (hash_clave IS NULL OR hash_clave LIKE '$argon2id$%'),
    -- Una cuenta activa siempre tiene contraseña.
    ADD CONSTRAINT ck_usuario_plataforma_activo_con_clave CHECK (estado <> 'ACTIVO' OR hash_clave IS NOT NULL);

-- A qué gimnasios entra cada diseñador de la plataforma. El superadmin no necesita asignación: entra a todos.
CREATE TABLE disenador_asignacion (
    usuario_plataforma_id BIGINT UNSIGNED NOT NULL,
    gimnasio_id           BIGINT UNSIGNED NOT NULL,
    asignado_en           DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (usuario_plataforma_id, gimnasio_id),
    INDEX ix_disenador_asignacion_gimnasio (gimnasio_id),
    CONSTRAINT fk_disenador_asignacion_usuario FOREIGN KEY (usuario_plataforma_id) REFERENCES usuario_plataforma (id) ON DELETE CASCADE,
    CONSTRAINT fk_disenador_asignacion_gimnasio FOREIGN KEY (gimnasio_id) REFERENCES gimnasio (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Invitaciones a cuentas del panel: mismo diseño que invitacion_personal de cada gimnasio (solo el SHA-256 del token).
CREATE TABLE invitacion_plataforma (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    usuario_plataforma_id BIGINT UNSIGNED NOT NULL,
    hash_token            CHAR(64)        NOT NULL,
    creada_ms             BIGINT          NOT NULL,
    expira_ms             BIGINT          NOT NULL,
    usada_ms              BIGINT          NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitacion_plataforma_token (hash_token),
    INDEX ix_invitacion_plataforma_usuario (usuario_plataforma_id),
    CONSTRAINT fk_invitacion_plataforma_usuario FOREIGN KEY (usuario_plataforma_id) REFERENCES usuario_plataforma (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- El pase de "Entrar a Gym X" dice con qué rol se entra: el superadmin con acceso total, el diseñador solo a diseñar.
ALTER TABLE acceso_superadmin
    ADD COLUMN rol VARCHAR(20) NOT NULL DEFAULT 'SUPERADMIN',
    ADD CONSTRAINT ck_acceso_superadmin_rol CHECK (rol IN ('SUPERADMIN', 'DISENADOR'));
