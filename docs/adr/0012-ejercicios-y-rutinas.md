# ADR-0012: Ejercicios, rutinas y registro de entrenamiento

- **Estado:** Aceptado (2026-12-05)
- **Fecha:** 2026-12-05
- **Decisores:** GuilleAV (terminar la Fase 1 para mostrarla en su PC), con propuesta técnica de Claude. Dos decisiones se
  tomaron por defecto porque esas preguntas no tuvieron respuesta: cualquier profesor arma rutinas para cualquier alumno,
  y los videos son enlaces externos. Se pueden cambiar.
- **Requisitos:** RUT-01 a RUT-04, UC-17, UC-18, RN-07. El kiosco (RUT-05/06) tiene su propio paso (F1-8).

## Contexto

La parte del sistema que más usa un alumno es su rutina: qué le toca hoy, cuántas series, con cuánto peso, y anotar
lo que hizo. El profesor arma y ajusta esas rutinas. La especificación pide un catálogo de ejercicios (de fábrica y
propios), rutinas con versiones y el registro real por serie **sin pisar** lo que indicó el profesor.

## Decisión

### 1. Un módulo nuevo: `entrenamiento`

Ejercicios, rutinas y registro, en la base de cada gimnasio. Usa a `plataforma`, `identidad` y `auditoria`.

### 2. Catálogo de ejercicios (F1-1)

- **De fábrica:** 81 ejercicios en español, con músculos principales y secundarios. Los trae la migración V13 a
  **cada** base de gimnasio, con un código fijo (`SENTADILLA_BARRA`), así una migración futura puede corregirlos o
  agregar más. No se editan, pero el gimnasio puede **ocultar** los que no usa.
- **Propios:** los crea el profesor o el administrador, sin código.
- **Nunca se borran:** una rutina vieja y el historial del alumno los necesitan. Se ocultan.
- El nombre no se repite. La intercalación de MySQL ignora mayúsculas y acentos: "Remo con banda elástica" y "REMO
  CON BANDA ELASTICA" son el mismo ejercicio. La búsqueda también los ignora.
- **Medida:** `REPETICIONES` (series × repeticiones × kilos) o `TIEMPO` (plancha, cinta).
- 20 músculos en 7 grupos (pecho, espalda, hombros, brazos, core, piernas, cardio), para filtrar.
- ¿Por qué copiar el catálogo a cada base y no leerlo del catálogo central? Para no mezclar bases en una misma consulta
  y para que el gimnasio pueda ocultar lo que no usa. Son unos pocos kilobytes por gimnasio.

### 3. Rutinas (F1-2)

- Una **rutina** es de un alumno: nombre, objetivo y vigencia. Tiene **versiones**.
- Cada versión tiene días (Día A, B, C…). Cada día tiene ejercicios en orden, cada ejercicio con su descanso, una
  nota y un video opcional, y sus **series planificadas** (repeticiones o tiempo, y peso sugerido).
- El profesor edita un **borrador** y lo **publica**. Una versión publicada **no cambia nunca**: el próximo cambio
  es una versión nueva. Así se sabe qué tenía indicado el alumno cada día.
- Por ahora, cualquier profesor (o administrador) arma rutinas para cualquier alumno del gimnasio. El profesor fijo
  (PRO-02) llega con la agenda.

### 4. Lo que hace el alumno (F1-3), separado de lo indicado (RN-07)

- **Sesión de entrenamiento:** "entrené el Día A hoy".
- **Serie realizada:** kilos y repeticiones (o tiempo) de cada serie. Apunta al ejercicio planificado de la versión
  que estaba vigente y, además, al ejercicio del catálogo. Por eso el progreso de "Sentadilla con barra" se ve
  aunque la rutina haya cambiado cinco veces.
- Lo indicado y lo realizado son **tablas distintas**: cambiar la rutina nunca toca el historial.
- Kilos en `DECIMAL(6,2)`: 22,5 kg exactos, sin errores de redondeo de un `double`.
- Concurrencia: se registra con un número de versión (bloqueo optimista). Si el alumno anota desde el celular y la
  tablet a la vez, el segundo se entera en vez de pisar al primero.

### 5. Videos (F1-4)

- Enlaces `https` de **YouTube o Vimeo** (lista cerrada, validada en el backend) en el ejercicio o en la rutina, que
  pisa el del ejercicio para ese alumno. La pantalla los incrusta con `youtube-nocookie.com`, que no deja cookies de
  seguimiento hasta que se reproduce.
- Subir videos propios (procesarlos con ffmpeg y streaming) queda para después de la demo.

### 6. Permisos

| Quién | Qué |
|---|---|
| PROFESOR, ADMINISTRADOR | Catálogo de ejercicios; armar y publicar rutinas de cualquier alumno; ver su progreso |
| ALUMNO | Solo **sus** rutinas publicadas y **su** registro (el backend filtra por el usuario de la sesión, nunca por un id que mande el navegador) |

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Catálogo de fábrica solo en `gym_platform` | Consultas que cruzan bases y no se podría ocultar por gimnasio. |
| Rutina en un JSON (como la página pública) | El progreso por ejercicio necesita consultas sobre series y ejercicios. JSON sirve para mostrar, no para medir. |
| Editar la rutina publicada en el lugar | Se pierde qué tenía indicado el alumno cuando entrenó. |
| Guardar lo realizado en la misma fila que lo planificado | Es justo lo que prohíbe RN-07: se pisa la indicación del profesor. |

## Consecuencias

- **Positivas:** historial confiable, progreso por ejercicio a través de versiones, catálogo útil desde el primer día.
- **Negativas:** más tablas. Publicar copia la versión anterior (unos cientos de filas por rutina: nada para MySQL).

## Cuándo revisar esta decisión (umbral)

- Un gimnasio pide editar los ejercicios de fábrica → permitir "copiar como propio".
- Más de ~500 ejercicios propios por gimnasio → búsqueda con índice de texto completo.
- Llega la agenda (Fase 2) → restringir rutinas a los alumnos asignados al profesor (PRO-02).
