-- =============================================================================
-- V13 — Catálogo de ejercicios (ADR-0012, RUT-01).
-- =============================================================================

-- Los músculos: una lista cerrada que define la plataforma (el código no cambia nunca; el nombre es lo que se ve).
CREATE TABLE musculo (
    codigo VARCHAR(30) NOT NULL,
    nombre VARCHAR(60) NOT NULL,
    grupo  VARCHAR(15) NOT NULL,    -- para filtrar: PECHO, ESPALDA, HOMBROS, BRAZOS, CORE, PIERNAS, CARDIO
    PRIMARY KEY (codigo),
    CONSTRAINT ck_musculo_codigo CHECK (REGEXP_LIKE(codigo, '^[A-Z][A-Z_]*$', 'c')),
    CONSTRAINT ck_musculo_grupo CHECK (grupo IN ('PECHO', 'ESPALDA', 'HOMBROS', 'BRAZOS', 'CORE', 'PIERNAS', 'CARDIO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Los ejercicios: los "de fábrica" (vienen con el sistema, iguales en todos los gimnasios, con un código fijo) y los
-- propios de cada gimnasio (sin código). Los de fábrica no se editan, pero el gimnasio puede ocultar los que no usa.
-- Nunca se borran: una rutina vieja puede usarlos y el historial del alumno los necesita.
CREATE TABLE ejercicio (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    codigo         VARCHAR(40)     NULL,            -- solo los de fábrica: así una migración futura los encuentra
    nombre         VARCHAR(80)     NOT NULL,
    descripcion    VARCHAR(500)    NULL,
    equipo         VARCHAR(15)     NOT NULL,
    medida         VARCHAR(12)     NOT NULL,        -- REPETICIONES (series × reps × kg) o TIEMPO (segundos o minutos)
    origen         VARCHAR(10)     NOT NULL,        -- FABRICA | GIMNASIO
    video_url      VARCHAR(300)    NULL,            -- enlace de YouTube o Vimeo (F1-4)
    activo         BOOLEAN         NOT NULL DEFAULT TRUE,
    creado_por     BIGINT UNSIGNED NULL,
    creado_en      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actualizado_en DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ejercicio_codigo (codigo),
    -- El nombre no se repite (la intercalación _ai_ci ignora mayúsculas y acentos: "Press" = "press" = "Prés").
    UNIQUE KEY uk_ejercicio_nombre (nombre),
    CONSTRAINT fk_ejercicio_creado_por FOREIGN KEY (creado_por) REFERENCES usuario (id) ON DELETE SET NULL,
    CONSTRAINT ck_ejercicio_origen CHECK (origen IN ('FABRICA', 'GIMNASIO')),
    CONSTRAINT ck_ejercicio_codigo_fabrica CHECK ((origen = 'FABRICA') = (codigo IS NOT NULL)),
    CONSTRAINT ck_ejercicio_equipo CHECK (equipo IN ('BARRA', 'MANCUERNAS', 'MAQUINA', 'POLEA', 'PESO_CORPORAL',
        'KETTLEBELL', 'BANDA', 'CARDIO', 'OTRO')),
    CONSTRAINT ck_ejercicio_medida CHECK (medida IN ('REPETICIONES', 'TIEMPO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Qué músculos trabaja cada ejercicio, principales y secundarios.
CREATE TABLE ejercicio_musculo (
    ejercicio_id   BIGINT UNSIGNED NOT NULL,
    musculo_codigo VARCHAR(30)     NOT NULL,
    tipo           VARCHAR(10)     NOT NULL,        -- PRINCIPAL | SECUNDARIO
    PRIMARY KEY (ejercicio_id, musculo_codigo),
    CONSTRAINT fk_ejmus_ejercicio FOREIGN KEY (ejercicio_id) REFERENCES ejercicio (id) ON DELETE CASCADE,
    CONSTRAINT fk_ejmus_musculo FOREIGN KEY (musculo_codigo) REFERENCES musculo (codigo),
    CONSTRAINT ck_ejmus_tipo CHECK (tipo IN ('PRINCIPAL', 'SECUNDARIO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------------------------------------------
-- El catálogo de fábrica (81 ejercicios). Agregar o corregir alguno = una migración nueva (nunca editar esta).
-- ---------------------------------------------------------------------------------------------------------------
INSERT INTO musculo (codigo, nombre, grupo) VALUES
    ('PECTORAL', 'Pectoral', 'PECHO'),
    ('DORSAL', 'Dorsal ancho', 'ESPALDA'),
    ('TRAPECIO', 'Trapecio', 'ESPALDA'),
    ('ROMBOIDES', 'Romboides', 'ESPALDA'),
    ('LUMBARES', 'Lumbares', 'ESPALDA'),
    ('DELTOIDES_ANTERIOR', 'Deltoides anterior', 'HOMBROS'),
    ('DELTOIDES_LATERAL', 'Deltoides lateral', 'HOMBROS'),
    ('DELTOIDES_POSTERIOR', 'Deltoides posterior', 'HOMBROS'),
    ('BICEPS', 'Bíceps', 'BRAZOS'),
    ('TRICEPS', 'Tríceps', 'BRAZOS'),
    ('ANTEBRAZO', 'Antebrazo', 'BRAZOS'),
    ('ABDOMINALES', 'Abdominales', 'CORE'),
    ('OBLICUOS', 'Oblicuos', 'CORE'),
    ('GLUTEOS', 'Glúteos', 'PIERNAS'),
    ('CUADRICEPS', 'Cuádriceps', 'PIERNAS'),
    ('ISQUIOTIBIALES', 'Isquiotibiales', 'PIERNAS'),
    ('ADUCTORES', 'Aductores', 'PIERNAS'),
    ('ABDUCTORES', 'Abductores', 'PIERNAS'),
    ('GEMELOS', 'Gemelos', 'PIERNAS'),
    ('CARDIOVASCULAR', 'Sistema cardiovascular', 'CARDIO');

INSERT INTO ejercicio (codigo, nombre, descripcion, equipo, medida, origen) VALUES
    ('PRESS_BANCA_BARRA', 'Press de banca con barra', 'Acostado en el banco, bajar la barra al pecho y empujar hasta extender los brazos.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('PRESS_BANCA_MANCUERNAS', 'Press de banca con mancuernas', 'Como el press con barra, con una mancuerna en cada mano y mayor recorrido.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('PRESS_INCLINADO_BARRA', 'Press inclinado con barra', 'En banco inclinado a 30–45°, enfatiza la parte alta del pecho.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('PRESS_INCLINADO_MANCUERNAS', 'Press inclinado con mancuernas', 'Banco inclinado, mancuernas desde los hombros hacia arriba.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('PRESS_DECLINADO', 'Press declinado', 'En banco declinado, enfatiza la parte baja del pecho.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('APERTURAS_MANCUERNAS', 'Aperturas con mancuernas', 'Brazos casi extendidos, abrir y cerrar en arco controlado.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('CRUCE_POLEAS', 'Cruce de poleas', 'De pie entre dos poleas altas, juntar las manos adelante.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('PEC_DECK', 'Pec deck (contractora)', 'En máquina, cerrar los brazos al frente apretando el pecho.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('FLEXIONES', 'Flexiones de brazos', 'Cuerpo recto, bajar el pecho al piso y empujar.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('FONDOS_PARALELAS', 'Fondos en paralelas', 'Sostenido en las paralelas, bajar flexionando los codos y subir.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('PRESS_MAQUINA_PECHO', 'Press de pecho en máquina', 'Empujar las manijas hacia adelante hasta extender los brazos.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('DOMINADAS', 'Dominadas', 'Colgado de la barra, subir hasta pasar el mentón.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('DOMINADAS_ASISTIDAS', 'Dominadas asistidas en máquina', 'Como la dominada, con un contrapeso que ayuda a subir.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('JALON_PECHO', 'Jalón al pecho', 'Sentado, bajar la barra de la polea alta hasta el pecho.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('JALON_AGARRE_CERRADO', 'Jalón con agarre cerrado', 'Jalón al pecho con un agarre estrecho (triángulo).', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('REMO_BARRA', 'Remo con barra', 'Torso inclinado, llevar la barra al abdomen.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('REMO_MANCUERNA', 'Remo con mancuerna a una mano', 'Apoyado en el banco, llevar la mancuerna hacia la cadera.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('REMO_POLEA_BAJA', 'Remo en polea baja', 'Sentado, tirar del agarre hacia el abdomen con la espalda recta.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('REMO_MAQUINA', 'Remo en máquina', 'Con el pecho apoyado, tirar de las manijas hacia atrás.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('PULLOVER_POLEA', 'Pullover en polea alta', 'De pie, brazos casi rectos, bajar la barra en arco hasta los muslos.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('PESO_MUERTO', 'Peso muerto', 'Levantar la barra del piso con la espalda neutra, extendiendo cadera y rodillas.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('ENCOGIMIENTOS', 'Encogimientos de hombros', 'Con peso en las manos, subir los hombros hacia las orejas.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('HIPEREXTENSIONES', 'Hiperextensiones lumbares', 'En el banco romano, bajar y subir el torso con la espalda neutra.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('FACE_PULL', 'Face pull', 'Tirar de la cuerda de la polea hacia la cara, abriendo los codos.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('PRESS_MILITAR', 'Press militar con barra', 'De pie, empujar la barra desde los hombros por encima de la cabeza.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('PRESS_HOMBROS_MANCUERNAS', 'Press de hombros con mancuernas', 'Sentado, empujar las mancuernas hacia arriba.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('PRESS_HOMBROS_MAQUINA', 'Press de hombros en máquina', 'Empujar las manijas hacia arriba hasta extender los brazos.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('VUELOS_LATERALES', 'Vuelos laterales', 'Elevar las mancuernas a los costados hasta la altura de los hombros.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('VUELOS_FRONTALES', 'Vuelos frontales', 'Elevar las mancuernas al frente hasta la altura de los hombros.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('VUELOS_POSTERIORES', 'Vuelos posteriores', 'Torso inclinado, abrir los brazos hacia los costados.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('VUELOS_LATERALES_POLEA', 'Vuelos laterales en polea', 'Elevación lateral con la polea baja, tensión constante.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('REMO_AL_MENTON', 'Remo al mentón', 'Subir la barra pegada al cuerpo hasta el pecho, codos arriba.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('CURL_BARRA', 'Curl de bíceps con barra', 'De pie, flexionar los codos subiendo la barra sin balancear.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('CURL_MANCUERNAS', 'Curl de bíceps con mancuernas', 'Flexionar los codos alternando o a la vez, girando la muñeca.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('CURL_MARTILLO', 'Curl martillo', 'Curl con las palmas enfrentadas (agarre neutro).', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('CURL_SCOTT', 'Curl en banco Scott', 'Con los brazos apoyados en el atril, flexionar los codos.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('CURL_POLEA', 'Curl de bíceps en polea', 'Curl con la polea baja, tensión durante todo el recorrido.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('CURL_CONCENTRADO', 'Curl concentrado', 'Sentado, codo apoyado en el muslo, subir la mancuerna.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('EXTENSION_TRICEPS_POLEA', 'Extensión de tríceps en polea', 'De pie, extender los codos bajando la barra o la cuerda.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('PRESS_FRANCES', 'Press francés', 'Acostado, bajar la barra hacia la frente flexionando solo los codos.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('EXTENSION_TRICEPS_NUCA', 'Extensión de tríceps tras nuca', 'Mancuerna detrás de la cabeza, extender los codos hacia arriba.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('PATADA_TRICEPS', 'Patada de tríceps', 'Torso inclinado, extender el codo hacia atrás.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('FONDOS_BANCO', 'Fondos en banco', 'Manos en el banco detrás del cuerpo, bajar y subir.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('PRESS_CERRADO', 'Press de banca agarre cerrado', 'Press de banca con las manos a la altura de los hombros.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('CURL_MUNECA', 'Curl de muñeca', 'Antebrazos apoyados, flexionar las muñecas.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('SENTADILLA_BARRA', 'Sentadilla con barra', 'Barra sobre la espalda alta, bajar flexionando cadera y rodillas, y subir.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('SENTADILLA_FRONTAL', 'Sentadilla frontal', 'Barra apoyada adelante, sobre los hombros, torso más erguido.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('SENTADILLA_GOBLET', 'Sentadilla goblet', 'Sosteniendo una pesa contra el pecho, sentadilla profunda.', 'KETTLEBELL', 'REPETICIONES', 'FABRICA'),
    ('SENTADILLA_BULGARA', 'Sentadilla búlgara', 'Pie trasero en el banco, bajar con la pierna de adelante.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('PRENSA', 'Prensa de piernas', 'Empujar la plataforma con los pies sin despegar la espalda.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('HACK_SQUAT', 'Sentadilla hack', 'Sentadilla guiada en máquina, espalda apoyada.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('ESTOCADAS', 'Estocadas', 'Dar un paso largo y bajar la rodilla de atrás hacia el piso.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('ESTOCADAS_CAMINANDO', 'Estocadas caminando', 'Estocadas avanzando, alternando piernas.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('SUBIDAS_CAJON', 'Subidas al cajón', 'Subir a un cajón con una pierna y bajar controlado.', 'MANCUERNAS', 'REPETICIONES', 'FABRICA'),
    ('EXTENSION_CUADRICEPS', 'Sillón de cuádriceps', 'Sentado, extender las rodillas levantando el rodillo.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('CURL_FEMORAL_ACOSTADO', 'Camilla de isquiotibiales', 'Acostado boca abajo, flexionar las rodillas.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('CURL_FEMORAL_SENTADO', 'Curl femoral sentado', 'Sentado, flexionar las rodillas empujando el rodillo hacia abajo.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('PESO_MUERTO_RUMANO', 'Peso muerto rumano', 'Rodillas apenas flexionadas, bajar la barra por los muslos llevando la cadera atrás.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('HIP_THRUST', 'Hip thrust', 'Espalda en el banco, elevar la cadera con la barra sobre ella.', 'BARRA', 'REPETICIONES', 'FABRICA'),
    ('PUENTE_GLUTEOS', 'Puente de glúteos', 'Acostado boca arriba, elevar la cadera apretando los glúteos.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('PATADA_GLUTEO_POLEA', 'Patada de glúteo en polea', 'Con el tobillo en la polea, llevar la pierna hacia atrás.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('ABDUCTORES_MAQUINA', 'Abductores en máquina', 'Sentado, abrir las piernas contra la resistencia.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('ADUCTORES_MAQUINA', 'Aductores en máquina', 'Sentado, cerrar las piernas contra la resistencia.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('GEMELOS_DE_PIE', 'Elevación de talones de pie', 'De pie, subir en puntas de pie y bajar lento.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('GEMELOS_SENTADO', 'Elevación de talones sentado', 'Sentado, con peso sobre las rodillas, subir los talones.', 'MAQUINA', 'REPETICIONES', 'FABRICA'),
    ('CRUNCH', 'Crunch abdominal', 'Acostado, despegar los hombros del piso contrayendo el abdomen.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('PLANCHA', 'Plancha', 'Apoyado en antebrazos y puntas de pie, cuerpo recto. Se mide en segundos.', 'PESO_CORPORAL', 'TIEMPO', 'FABRICA'),
    ('PLANCHA_LATERAL', 'Plancha lateral', 'De costado sobre un antebrazo, cadera arriba. Se mide en segundos.', 'PESO_CORPORAL', 'TIEMPO', 'FABRICA'),
    ('ELEVACION_PIERNAS', 'Elevación de piernas colgado', 'Colgado de la barra, subir las piernas sin balanceo.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('CRUNCH_POLEA', 'Crunch en polea', 'De rodillas frente a la polea alta, flexionar el torso.', 'POLEA', 'REPETICIONES', 'FABRICA'),
    ('RUSSIAN_TWIST', 'Giros rusos', 'Sentado con los pies elevados, girar el torso de lado a lado.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('RUEDA_ABDOMINAL', 'Rueda abdominal', 'De rodillas, rodar hacia adelante y volver sin arquear la espalda.', 'OTRO', 'REPETICIONES', 'FABRICA'),
    ('MOUNTAIN_CLIMBERS', 'Escaladores', 'En posición de plancha, llevar las rodillas al pecho alternando, rápido.', 'PESO_CORPORAL', 'TIEMPO', 'FABRICA'),
    ('KETTLEBELL_SWING', 'Swing con pesa rusa', 'Balancear la pesa entre las piernas y proyectarla con la cadera.', 'KETTLEBELL', 'REPETICIONES', 'FABRICA'),
    ('BURPEES', 'Burpees', 'Bajar a plancha, flexión, volver a pararse y saltar.', 'PESO_CORPORAL', 'REPETICIONES', 'FABRICA'),
    ('SALTO_SOGA', 'Salto con soga', 'Saltar la soga a ritmo constante.', 'OTRO', 'TIEMPO', 'FABRICA'),
    ('CINTA', 'Cinta (caminar o correr)', 'Caminar o correr en la cinta. Se mide en minutos.', 'CARDIO', 'TIEMPO', 'FABRICA'),
    ('BICICLETA_FIJA', 'Bicicleta fija', 'Pedalear a ritmo constante o por intervalos.', 'CARDIO', 'TIEMPO', 'FABRICA'),
    ('ELIPTICO', 'Elíptico', 'Movimiento de bajo impacto para piernas y brazos.', 'CARDIO', 'TIEMPO', 'FABRICA'),
    ('REMO_ERGOMETRO', 'Remo ergómetro', 'Remada en máquina: piernas, espalda y brazos en secuencia.', 'CARDIO', 'TIEMPO', 'FABRICA'),
    ('ESCALADORA', 'Escaladora', 'Subir escalones en máquina a ritmo constante.', 'CARDIO', 'TIEMPO', 'FABRICA');

INSERT INTO ejercicio_musculo (ejercicio_id, musculo_codigo, tipo)
SELECT e.id, v.musculo, v.tipo FROM (
SELECT 'PRESS_BANCA_BARRA' AS codigo, 'PECTORAL' AS musculo, 'PRINCIPAL' AS tipo
    UNION ALL SELECT 'PRESS_BANCA_BARRA', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_BANCA_BARRA', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_BANCA_MANCUERNAS', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_BANCA_MANCUERNAS', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_BANCA_MANCUERNAS', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_INCLINADO_BARRA', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_INCLINADO_BARRA', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_INCLINADO_BARRA', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_INCLINADO_MANCUERNAS', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_INCLINADO_MANCUERNAS', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_INCLINADO_MANCUERNAS', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_DECLINADO', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_DECLINADO', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'APERTURAS_MANCUERNAS', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'APERTURAS_MANCUERNAS', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'CRUCE_POLEAS', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'CRUCE_POLEAS', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PEC_DECK', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'PEC_DECK', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'FLEXIONES', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'FLEXIONES', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'FLEXIONES', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'FLEXIONES', 'ABDOMINALES', 'SECUNDARIO'
    UNION ALL SELECT 'FONDOS_PARALELAS', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'FONDOS_PARALELAS', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'FONDOS_PARALELAS', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_MAQUINA_PECHO', 'PECTORAL', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_MAQUINA_PECHO', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_MAQUINA_PECHO', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'DOMINADAS', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'DOMINADAS', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'DOMINADAS', 'ROMBOIDES', 'SECUNDARIO'
    UNION ALL SELECT 'DOMINADAS', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'DOMINADAS_ASISTIDAS', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'DOMINADAS_ASISTIDAS', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'DOMINADAS_ASISTIDAS', 'ROMBOIDES', 'SECUNDARIO'
    UNION ALL SELECT 'JALON_PECHO', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'JALON_PECHO', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'JALON_PECHO', 'ROMBOIDES', 'SECUNDARIO'
    UNION ALL SELECT 'JALON_AGARRE_CERRADO', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'JALON_AGARRE_CERRADO', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_BARRA', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_BARRA', 'ROMBOIDES', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_BARRA', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_BARRA', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_BARRA', 'DELTOIDES_POSTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_MANCUERNA', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_MANCUERNA', 'ROMBOIDES', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_MANCUERNA', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_POLEA_BAJA', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_POLEA_BAJA', 'ROMBOIDES', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_POLEA_BAJA', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_POLEA_BAJA', 'DELTOIDES_POSTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_MAQUINA', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_MAQUINA', 'ROMBOIDES', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_MAQUINA', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PULLOVER_POLEA', 'DORSAL', 'PRINCIPAL'
    UNION ALL SELECT 'PULLOVER_POLEA', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PESO_MUERTO', 'ISQUIOTIBIALES', 'PRINCIPAL'
    UNION ALL SELECT 'PESO_MUERTO', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'PESO_MUERTO', 'LUMBARES', 'PRINCIPAL'
    UNION ALL SELECT 'PESO_MUERTO', 'DORSAL', 'SECUNDARIO'
    UNION ALL SELECT 'PESO_MUERTO', 'TRAPECIO', 'SECUNDARIO'
    UNION ALL SELECT 'PESO_MUERTO', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'PESO_MUERTO', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'ENCOGIMIENTOS', 'TRAPECIO', 'PRINCIPAL'
    UNION ALL SELECT 'ENCOGIMIENTOS', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'HIPEREXTENSIONES', 'LUMBARES', 'PRINCIPAL'
    UNION ALL SELECT 'HIPEREXTENSIONES', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'HIPEREXTENSIONES', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'FACE_PULL', 'DELTOIDES_POSTERIOR', 'PRINCIPAL'
    UNION ALL SELECT 'FACE_PULL', 'TRAPECIO', 'SECUNDARIO'
    UNION ALL SELECT 'FACE_PULL', 'ROMBOIDES', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_MILITAR', 'DELTOIDES_ANTERIOR', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_MILITAR', 'DELTOIDES_LATERAL', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_MILITAR', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_HOMBROS_MANCUERNAS', 'DELTOIDES_ANTERIOR', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_HOMBROS_MANCUERNAS', 'DELTOIDES_LATERAL', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_HOMBROS_MANCUERNAS', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_HOMBROS_MAQUINA', 'DELTOIDES_ANTERIOR', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_HOMBROS_MAQUINA', 'DELTOIDES_LATERAL', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_HOMBROS_MAQUINA', 'TRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'VUELOS_LATERALES', 'DELTOIDES_LATERAL', 'PRINCIPAL'
    UNION ALL SELECT 'VUELOS_LATERALES', 'TRAPECIO', 'SECUNDARIO'
    UNION ALL SELECT 'VUELOS_FRONTALES', 'DELTOIDES_ANTERIOR', 'PRINCIPAL'
    UNION ALL SELECT 'VUELOS_FRONTALES', 'PECTORAL', 'SECUNDARIO'
    UNION ALL SELECT 'VUELOS_POSTERIORES', 'DELTOIDES_POSTERIOR', 'PRINCIPAL'
    UNION ALL SELECT 'VUELOS_POSTERIORES', 'ROMBOIDES', 'SECUNDARIO'
    UNION ALL SELECT 'VUELOS_POSTERIORES', 'TRAPECIO', 'SECUNDARIO'
    UNION ALL SELECT 'VUELOS_LATERALES_POLEA', 'DELTOIDES_LATERAL', 'PRINCIPAL'
    UNION ALL SELECT 'VUELOS_LATERALES_POLEA', 'TRAPECIO', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_AL_MENTON', 'DELTOIDES_LATERAL', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_AL_MENTON', 'TRAPECIO', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_AL_MENTON', 'BICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_BARRA', 'BICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_BARRA', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_MANCUERNAS', 'BICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_MANCUERNAS', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_MARTILLO', 'BICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_MARTILLO', 'ANTEBRAZO', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_SCOTT', 'BICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_SCOTT', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_POLEA', 'BICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_POLEA', 'ANTEBRAZO', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_CONCENTRADO', 'BICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'EXTENSION_TRICEPS_POLEA', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_FRANCES', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'EXTENSION_TRICEPS_NUCA', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'PATADA_TRICEPS', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'FONDOS_BANCO', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'FONDOS_BANCO', 'PECTORAL', 'SECUNDARIO'
    UNION ALL SELECT 'FONDOS_BANCO', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'PRESS_CERRADO', 'TRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'PRESS_CERRADO', 'PECTORAL', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_MUNECA', 'ANTEBRAZO', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_BARRA', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_BARRA', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_BARRA', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'SENTADILLA_BARRA', 'ADUCTORES', 'SECUNDARIO'
    UNION ALL SELECT 'SENTADILLA_BARRA', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'SENTADILLA_FRONTAL', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_FRONTAL', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'SENTADILLA_FRONTAL', 'ABDOMINALES', 'SECUNDARIO'
    UNION ALL SELECT 'SENTADILLA_GOBLET', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_GOBLET', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_GOBLET', 'ABDOMINALES', 'SECUNDARIO'
    UNION ALL SELECT 'SENTADILLA_BULGARA', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_BULGARA', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'SENTADILLA_BULGARA', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'PRENSA', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'PRENSA', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'PRENSA', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'HACK_SQUAT', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'HACK_SQUAT', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'ESTOCADAS', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'ESTOCADAS', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'ESTOCADAS', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'ESTOCADAS', 'ADUCTORES', 'SECUNDARIO'
    UNION ALL SELECT 'ESTOCADAS_CAMINANDO', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'ESTOCADAS_CAMINANDO', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'ESTOCADAS_CAMINANDO', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'SUBIDAS_CAJON', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'SUBIDAS_CAJON', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'SUBIDAS_CAJON', 'GEMELOS', 'SECUNDARIO'
    UNION ALL SELECT 'EXTENSION_CUADRICEPS', 'CUADRICEPS', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_FEMORAL_ACOSTADO', 'ISQUIOTIBIALES', 'PRINCIPAL'
    UNION ALL SELECT 'CURL_FEMORAL_ACOSTADO', 'GEMELOS', 'SECUNDARIO'
    UNION ALL SELECT 'CURL_FEMORAL_SENTADO', 'ISQUIOTIBIALES', 'PRINCIPAL'
    UNION ALL SELECT 'PESO_MUERTO_RUMANO', 'ISQUIOTIBIALES', 'PRINCIPAL'
    UNION ALL SELECT 'PESO_MUERTO_RUMANO', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'PESO_MUERTO_RUMANO', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'HIP_THRUST', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'HIP_THRUST', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'PUENTE_GLUTEOS', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'PUENTE_GLUTEOS', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'PUENTE_GLUTEOS', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'PATADA_GLUTEO_POLEA', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'PATADA_GLUTEO_POLEA', 'ISQUIOTIBIALES', 'SECUNDARIO'
    UNION ALL SELECT 'ABDUCTORES_MAQUINA', 'ABDUCTORES', 'PRINCIPAL'
    UNION ALL SELECT 'ABDUCTORES_MAQUINA', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'ADUCTORES_MAQUINA', 'ADUCTORES', 'PRINCIPAL'
    UNION ALL SELECT 'GEMELOS_DE_PIE', 'GEMELOS', 'PRINCIPAL'
    UNION ALL SELECT 'GEMELOS_SENTADO', 'GEMELOS', 'PRINCIPAL'
    UNION ALL SELECT 'CRUNCH', 'ABDOMINALES', 'PRINCIPAL'
    UNION ALL SELECT 'PLANCHA', 'ABDOMINALES', 'PRINCIPAL'
    UNION ALL SELECT 'PLANCHA', 'OBLICUOS', 'SECUNDARIO'
    UNION ALL SELECT 'PLANCHA', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'PLANCHA', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'PLANCHA_LATERAL', 'OBLICUOS', 'PRINCIPAL'
    UNION ALL SELECT 'PLANCHA_LATERAL', 'ABDOMINALES', 'SECUNDARIO'
    UNION ALL SELECT 'PLANCHA_LATERAL', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'ELEVACION_PIERNAS', 'ABDOMINALES', 'PRINCIPAL'
    UNION ALL SELECT 'ELEVACION_PIERNAS', 'OBLICUOS', 'SECUNDARIO'
    UNION ALL SELECT 'CRUNCH_POLEA', 'ABDOMINALES', 'PRINCIPAL'
    UNION ALL SELECT 'RUSSIAN_TWIST', 'OBLICUOS', 'PRINCIPAL'
    UNION ALL SELECT 'RUSSIAN_TWIST', 'ABDOMINALES', 'SECUNDARIO'
    UNION ALL SELECT 'RUEDA_ABDOMINAL', 'ABDOMINALES', 'PRINCIPAL'
    UNION ALL SELECT 'RUEDA_ABDOMINAL', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'RUEDA_ABDOMINAL', 'DORSAL', 'SECUNDARIO'
    UNION ALL SELECT 'MOUNTAIN_CLIMBERS', 'ABDOMINALES', 'PRINCIPAL'
    UNION ALL SELECT 'MOUNTAIN_CLIMBERS', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'MOUNTAIN_CLIMBERS', 'CARDIOVASCULAR', 'SECUNDARIO'
    UNION ALL SELECT 'KETTLEBELL_SWING', 'GLUTEOS', 'PRINCIPAL'
    UNION ALL SELECT 'KETTLEBELL_SWING', 'ISQUIOTIBIALES', 'PRINCIPAL'
    UNION ALL SELECT 'KETTLEBELL_SWING', 'LUMBARES', 'SECUNDARIO'
    UNION ALL SELECT 'KETTLEBELL_SWING', 'DELTOIDES_ANTERIOR', 'SECUNDARIO'
    UNION ALL SELECT 'KETTLEBELL_SWING', 'CARDIOVASCULAR', 'SECUNDARIO'
    UNION ALL SELECT 'BURPEES', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'BURPEES', 'PECTORAL', 'SECUNDARIO'
    UNION ALL SELECT 'BURPEES', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'SALTO_SOGA', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'SALTO_SOGA', 'GEMELOS', 'SECUNDARIO'
    UNION ALL SELECT 'CINTA', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'CINTA', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'CINTA', 'GEMELOS', 'SECUNDARIO'
    UNION ALL SELECT 'BICICLETA_FIJA', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'BICICLETA_FIJA', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'ELIPTICO', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'ELIPTICO', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'ELIPTICO', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_ERGOMETRO', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'REMO_ERGOMETRO', 'DORSAL', 'SECUNDARIO'
    UNION ALL SELECT 'REMO_ERGOMETRO', 'CUADRICEPS', 'SECUNDARIO'
    UNION ALL SELECT 'ESCALADORA', 'CARDIOVASCULAR', 'PRINCIPAL'
    UNION ALL SELECT 'ESCALADORA', 'GLUTEOS', 'SECUNDARIO'
    UNION ALL SELECT 'ESCALADORA', 'CUADRICEPS', 'SECUNDARIO'
) v JOIN ejercicio e ON e.codigo = v.codigo;
