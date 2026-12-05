# ADR-0010: Inscripción pública desde la página del gimnasio

- **Estado:** Aceptado (2026-12-05)
- **Fecha:** 2026-12-05
- **Decisores:** GuilleAV (dueño del producto: eligió ALTCHA), con propuesta técnica de Claude. La bandeja en los dos
  modos y el correo confirmado son la propuesta recomendada, tomada por defecto (el dueño no respondió esas dos
  preguntas): se pueden cambiar.
- **Requisitos:** INS-01, UC-02, WEB-03; completa el punto 4 del ADR-0007 §2

## Contexto

Hasta ahora solo se inscribe en el mostrador. La página pública (ADR-0009) tiene un botón "Inscribite" que tiene
que llevar a un formulario. Un formulario abierto a internet atrae robots (spam), correos inventados o ajenos, y
sirve para averiguar quién es alumno si responde distinto según el correo.

## Decisión

### 1. El recorrido

1. El interesado completa `/inscripcion` en el dominio del gimnasio: nombre, apellido, correo (**obligatorio**),
   celular y fecha de nacimiento. Los mismos datos que en el mostrador.
2. La respuesta es **siempre la misma**: "Te mandamos un correo para confirmar".
3. Le llega un enlace para **confirmar su correo** (24 horas, un solo uso, token en el fragmento `#t=`).
4. Al confirmar, la solicitud entra a la **bandeja "Solicitudes"** de la recepción.
5. Administrador o Recepción la **aprueban** (se crea la inscripción y sale la invitación para completar la ficha,
   igual que en el mostrador) o la **rechazan** (correo genérico; el motivo queda interno).

La bandeja se usa en los **dos modos** (`SIMPLE` y `COMPLETO`): en el mostrador alguien ya vio a la persona; en la
web, no. El modo sigue decidiendo qué pasa después de la ficha (ADR-0007 §1).

### 2. La solicitud no es un alumno

Los datos quedan en `solicitud_inscripcion` hasta que se aprueban. Recién ahí se crean el alumno, su cuenta y la
inscripción (origen `WEB`). Así un formulario de spam o una solicitud rechazada no ensucian la lista de alumnos ni
ocupan un correo.

### 3. Contra robots y abusos

| Capa | Qué hace |
|---|---|
| **ALTCHA** (elegido) | El navegador resuelve una prueba de trabajo (hashes SHA-256) en uno o dos segundos, sin imágenes. Lo genera y verifica nuestro backend con una clave HMAC (`GYM_ALTCHA_CLAVE`): no se le manda nada a terceros. Cada desafío vale 10 minutos y sirve **una sola vez**. |
| Campo trampa | Un campo invisible para las personas. Si viene completo, se responde igual y no se hace nada. |
| Límite por IP | 5 envíos por hora por IP y por gimnasio (la IP se guarda como SHA-256). |
| Límite por correo | Como mucho un correo de confirmación cada 10 minutos por dirección. |

Se implementó la verificación de ALTCHA en Java (protocolo v2 del widget 3.x, algoritmo SHA-256): son unas 100
líneas, probadas contra un vector generado con la librería oficial. No hay librería Java oficial del protocolo v2.

### 4. Privacidad

- La respuesta del formulario no cambia según el correo.
- Si el correo ya es de un alumno o usuario del gimnasio, en vez de la confirmación le llega "ya tenés una cuenta"
  con el enlace a "Olvidé mi contraseña". Solo lo lee el dueño del correo.
- Las solicitudes sin confirmar se borran a las 24 horas.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Cloudflare Turnstile | Más fuerte, pero depende de un tercero que recibe datos del visitante. |
| Solo límite y campo trampa | Lo frena un robot simple, no uno pensado para el sitio. |
| Aprobación automática en modo simple | Cualquiera entraría al gimnasio desde internet sin que nadie lo vea. |
| Correo sin confirmar | La bandeja se llenaría de correos inventados o ajenos. |
| Crear el alumno al recibir el formulario | El spam y los rechazos quedarían como alumnos y ocuparían el correo. |

## Consecuencias

- **Positivas:** la página pública suma inscripciones sin trabajo extra en el mostrador; el spam no llega a la bandeja.
- **Negativas:** el interesado tiene un paso más (confirmar el correo); hay una clave más que configurar en producción.

## Cuándo revisar esta decisión (umbral)

- Spam que pasa ALTCHA → subir la dificultad (`gym.altcha.prefijo`) o sumar Turnstile como segunda capa.
- La recepción no da abasto con la bandeja → aprobación automática opcional por gimnasio.
- El widget deja de aceptar este protocolo → actualizar la verificación (el test de vector lo detecta).
