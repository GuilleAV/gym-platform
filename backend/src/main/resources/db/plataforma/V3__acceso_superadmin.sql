-- "Entrar a Gym X" (ADR-0003 §2): el superadmin entra a un gimnasio con un token de un solo uso que vale 60
-- segundos y se canjea en el dominio de ese gimnasio. Así el gimnasio sigue saliendo del dominio y de la sesión:
-- no existe ningún endpoint de gimnasio que reciba "qué gimnasio" por parámetro.

CREATE TABLE acceso_superadmin (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    gimnasio_id      BIGINT UNSIGNED NOT NULL,   -- el ÚNICO gimnasio donde sirve
    superadmin_email VARCHAR(254)    NOT NULL,
    hash_token       CHAR(64)        NOT NULL,   -- SHA-256: el token en claro solo viaja en la redirección
    creado_ms        BIGINT          NOT NULL,
    expira_ms        BIGINT          NOT NULL,
    usado_ms         BIGINT          NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_acceso_superadmin_token (hash_token),
    INDEX ix_acceso_superadmin_creado (creado_ms),
    CONSTRAINT fk_acceso_superadmin_gimnasio FOREIGN KEY (gimnasio_id) REFERENCES gimnasio (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
