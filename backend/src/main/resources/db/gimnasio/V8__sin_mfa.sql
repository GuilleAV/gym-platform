-- =============================================================================
-- V8 — Se quita el MFA (ADR-0008): ingreso con correo y contraseña, igual para todos.
-- =============================================================================
-- Las migraciones V4 (que creó estas tablas) no se editan: se deshace con una migración nueva.

DROP TABLE codigo_recuperacion;
DROP TABLE usuario_mfa;

-- Los roles se quedan (deciden quién entra a la recepción); solo se quita el campo mfa.
ALTER TABLE rol DROP COLUMN mfa;
