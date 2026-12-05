# ADR-0013: Profesores — ficha y postulación desde la web

- **Estado:** Aceptado (2026-12-05)
- **Decisores:** GuilleAV (dueño: "terminemos la Fase 1"), con propuesta técnica de Claude, tomada por defecto
- **Requisitos:** PRO-01 (ficha), WEB-03 y UC-03 (postulación), INS-05 (el rol lo asigna el sistema)
- **Se apoya en:** ADR-0010 (recorrido y antirrobots de la inscripción pública), paso 3 (invitación al personal)

## Decisión

### 1. Postulación (`/postulacion`, "Trabajá con nosotros")

- Datos: nombre, apellido, correo, celular, formación, especialidades y presentación (opcional).
- **El mismo recorrido y las mismas defensas que la inscripción de alumnos** (ADR-0010): ALTCHA, campo trampa,
  límite por IP (compartido entre los dos formularios), correo para confirmar (24 h, un uso, token en `#t=`) y la
  misma respuesta exista o no el correo.
- Vive en `postulacion_profesor` (no es una cuenta): el spam y los rechazos no crean usuarios.
- **Solo el ADMINISTRADOR decide** (contratar es de la dirección, no de la recepción).
  - **Aprobar** = invitar al personal con el rol `PROFESOR` (la invitación que ya existe: elige su contraseña) +
    crear su ficha con lo que escribió. En una transacción con la postulación bloqueada.
  - **Rechazar** = correo genérico; el motivo queda interno.

### 2. Ficha del profesor (`profesor`)

- Lo profesional: celular, formación, especialidades, presentación y **visible en la web** (solo el administrador).
- "Profesor" = cuenta con el rol `PROFESOR`. La ficha es opcional: quien fue invitado desde "Personal" aparece en
  la lista con la ficha vacía y se crea al guardarla.
- El administrador edita todas (`/profesores`); cada profesor la suya (`/mi-perfil`, sale de la sesión).

### 3. Módulos

- `profesores` (nuevo): la ficha. No depende de `inscripcion`.
- La postulación queda en `inscripcion`, que ya tiene el antirrobots y el recorrido de confirmación, y llama a
  `profesores` y a `identidad` (invitación) al aprobar.

## Pendiente (con umbral de revisión)

- **Horarios, presencia y capacidad** (PRO-02 a PRO-04): con la agenda (Fase 2).
- **Bloque "Profesores" de la página pública:** hoy se carga a mano (ADR-0009). Cuando se quiera, se alimenta de las
  fichas con `visible_en_web`. Revisar al hacer la demo con el gimnasio.
- **Suspender a un profesor** ("habilitación administrativa", PRO-01): todavía no existe. Se agrega junto con la
  baja de personal, antes de usar el sistema con datos reales.
