-- Invitación del personal (paso 2B; la usa también el paso 3): el administrador (o el superadmin, al crear el
-- gimnasio) invita a alguien por correo; la persona abre el enlace y ELIGE su contraseña. Nadie más la conoce.
-- Distinta de "invitacion" (ADR-0007), que es para que un alumno complete su ficha.

CREATE TABLE invitacion_personal (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    usuario_id  BIGINT UNSIGNED NOT NULL,
    -- SHA-256 del token: el token en claro solo viaja en el correo. Si se filtra la base, no sirve.
    hash_token  CHAR(64)        NOT NULL,
    creada_ms   BIGINT          NOT NULL,
    expira_ms   BIGINT          NOT NULL,
    usada_ms    BIGINT          NULL,       -- NULL = vigente; al usarla (o anularla por una nueva) se completa
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitacion_personal_token (hash_token),
    INDEX ix_invitacion_personal_usuario (usuario_id),
    CONSTRAINT fk_invitacion_personal_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
