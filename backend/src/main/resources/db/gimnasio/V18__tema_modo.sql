-- Modo del tema (ADR-0017): CLARO (fondo blanco) u OSCURO (fondo negro, como DARE Training).
-- Es una opción cerrada, no CSS libre: el gimnasio elige entre presets que ya sabemos que se ven bien.
-- Los gimnasios existentes quedan en CLARO: se ven exactamente igual que antes.
ALTER TABLE pagina_tema
    ADD COLUMN modo VARCHAR(10) NOT NULL DEFAULT 'CLARO' AFTER color_secundario,
    ADD CONSTRAINT ck_pagina_tema_modo CHECK (modo IN ('CLARO', 'OSCURO'));
