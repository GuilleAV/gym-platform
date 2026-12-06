# ADR-0016: El kiosco (tablet del gimnasio)

- **Estado:** Aceptado (2026-12-05)
- **Decisores:** GuilleAV ("terminemos la Fase 1"), con propuesta técnica de Claude, tomada por defecto
- **Requisitos:** RUT-05, RUT-06, ACC-01, ACC-02, UC-15, UC-16, UC-17, RN-08; revisión de la especificación §5 (riesgos
  del kiosco: tarjetas públicas y PIN por fuerza bruta)

## Decisión

### 1. La tablet se enrola (no es "un navegador cualquiera")

- El administrador crea la terminal en `/kiosco/terminales` → **código de 8 caracteres, un solo uso, 10 minutos**
  (sin O/0, I/1 ni L: se tipea en una tablet).
- En la tablet, `/kiosco` → el código → cookie `__Host-KIOSCO` **HttpOnly, Secure, SameSite=Strict**, un año.
- En la base se guarda solo el SHA-256 del código y del token. **Revocar** borra el token y las autorizaciones
  abiertas: la tablet deja de funcionar en el próximo pedido.
- `/api/kiosco/**` no usa la sesión de usuario: cada pedido trae la cookie de la tablet y `KioscoController` la
  verifica. La administración de terminales sí exige ADMINISTRADOR.

### 2. PIN de 6 dígitos

- Argon2 (como las contraseñas). Se rechazan los fáciles: repetidos, seguidos, patrones de 2 o 3 dígitos.
- **Por alumno:** 5 fallos → 1 minuto, y se duplica en cada fallo hasta 1 hora. **Por tablet:** 20 fallos en
  10 minutos → la tablet no acepta PINs por 10 minutos (frena a quien prueba un PIN común con muchos DNI).
- "DNI o PIN incorrecto" siempre igual, y con el mismo tiempo de respuesta aunque el DNI no exista (se calcula un
  Argon2 de relleno). Así no se averigua qué DNI son alumnos. (Una vez bloqueado un alumno, el 429 sí lo delata: es
  aceptable frente a lo que cuesta llegar ahí.)
- Lo elige el alumno en `/mi-kiosco`; quien no usa la app, en el mostrador (la recepción lo carga en su ficha).

### 3. "Entré" (ACC-01)

- DNI + PIN → asistencia del día. Tocar dos veces no duplica (una abierta por alumno, garantizado por la base).
- Pasadas **4 horas** deja de figurar como presente; esa salida se guarda como `AUTOMATICA` (estimada) y nunca se
  muestra como comprobada (RN-08). "Me voy" en la tablet guarda una salida `MANUAL`.

### 4. Tablero de presentes (privacidad)

- Solo el **alias que elige el alumno** (sugerido: "Lucía G."), sin foto, y **solo si aceptó aparecer**
  (consentimiento explícito, desactivado por defecto). Los demás cuentan en "N personas entrenando".
- Cada tarjeta lleva el id de la asistencia, no el del alumno.

### 5. Rutina y series con el PIN (UC-16, UC-17)

- Tarjeta (o DNI) + PIN → **autorización temporal**: 2 minutos sin uso o 15 en total. Va en un header, vive solo en
  la memoria de la página y está atada a ESA tablet. Abrir una nueva cierra la anterior de la misma tablet.
- La pantalla de la sesión es **la misma que la del celular** (`PantallaSesion` con una `FuenteDeEntrenamiento`), y
  el backend usa el mismo `Entrenamientos`: una sola lógica, dos pantallas. La sesión queda con origen `KIOSCO`.

### 6. Sincronización (RUT-06)

- *Polling*: el tablero cada 10 s; la sesión abierta (en la tablet y en el celular) cada 5 s, sin pisar lo que se
  está tipeando. El bloqueo optimista (versión) ya impide que un dispositivo pise al otro.

## Cuándo revisar (umbral)

- Más de ~20 tablets por gimnasio o más de ~200 alumnos entrenando a la vez → pasar a SSE (el servidor avisa) en vez
  de preguntar cada pocos segundos.
- Llega el molinete (ACC-03) → la entrada la marca el molinete y el kiosco queda para la rutina.
- Llega el módulo comercial → "Entré" consulta deuda y vigencia (ACC-04) antes de registrar la asistencia.
- Hace falta funcionar sin internet en el gimnasio → cola local en la tablet y sincronización al volver la conexión.
