# ADR-0008: Ingreso con contraseña, sin MFA

- **Estado:** Aceptado (2026-12-04)
- **Fecha:** 2026-12-04
- **Decisores:** GuilleAV (dueño del producto: decisión), con propuesta técnica de Claude
- **Reemplaza:** el MFA del ADR-0003 (también para el superadmin), el campo `mfa` de los roles del ADR-0005 y el
  ingreso con código por correo del ADR-0006. El resto de esos ADR sigue vigente.

## Contexto

Al probar el sistema, el dueño del producto vio que entrar con un código por correo **cada vez** es incómodo
("imaginate cada vez que querés ingresar, ir al correo") y que los usuarios están acostumbrados a recordar una
contraseña. Decidió simplificar el ingreso al máximo y con las mismas reglas para todos.

## Decisión

1. **Se entra con correo y contraseña**, con las mismas reglas para alumnos, personal y administradores.
2. **Contraseña:** mínimo **4 caracteres** (máximo 128, contra abusos), sin reglas de composición y sin lista de
   contraseñas prohibidas. Se sigue guardando con **Argon2id** (`Contrasenias`).
3. **"Olvidé mi contraseña"** es el único uso del correo para entrar:
   `POST /api/sesion/clave/olvide` manda un código de 6 dígitos (las reglas del ADR-0006 §3: 10 minutos,
   5 intentos, 1 envío por minuto y 5 por hora, siempre 202) y `POST /api/sesion/clave/restablecer` con el
   código elige la contraseña nueva y deja la sesión iniciada.
4. **Invitación:** sigue llegando por correo (comprueba que el correo es de la persona). Al completar la ficha,
   la persona **elige su contraseña**. Quien no tiene correo no tiene cuenta (ADR-0007 §5). Si la recepción
   completa en el mostrador la ficha de alguien que sí tiene correo, esa persona entra la primera vez con
   "Olvidé mi contraseña".
5. **"Recordarme":** lo resuelve el navegador, que guarda la contraseña. Los campos se marcan con `autocomplete`
   (`username`, `current-password`, `new-password`) para que Chrome, Edge y el celular ofrezcan guardarla.
6. **Sin MFA:** se borran la app de códigos (TOTP), el QR, los códigos de recuperación, el campo `mfa` de los
   roles (V8) y `CifradoDeDatos` (solo lo usaba el MFA). **Los roles se quedan:** deciden quién entra a la recepción.
7. **Sesión:** se cierra después de **2 horas sin uso** (antes 30 minutos) y como máximo a las **12 horas** del ingreso.

**Se mantiene sin cambios:** el bloqueo por intentos fallidos (por cuenta y por IP), no revelar qué correos están
registrados, la sesión por gimnasio, CSRF y la auditoría.

## Alternativas consideradas

| Alternativa | Por qué se descartó |
|---|---|
| Código por correo como forma principal (ADR-0006) | Incómodo como rutina diaria. |
| "Recordarme" de 30 días hecho por el sistema | El dueño prefiere que lo resuelva el navegador guardando la contraseña. |
| MFA para el personal | El dueño quiere las mismas reglas para todos y sin app de autenticación. |
| Mínimo de 10 o 12 caracteres y lista de contraseñas prohibidas | El dueño prefiere dejarlo libre, con un mínimo de 4. |
| Dejar el MFA programado pero apagado | Código que hay que mantener aunque no se use. Queda en la historia de Git (PR #13 y #14). |

## Consecuencias

- **Positivas:**
  - Ingreso conocido y rápido, sobre todo con la contraseña guardada en el navegador.
  - Menos código y menos tests que mantener.
- **Negativas / riesgo asumido:**
  - Las contraseñas cortas (`1234`) se adivinan con facilidad si alguien conoce a la persona. Contra quien prueba
    desde la página, el bloqueo por intentos limita a unos pocos intentos por hora por cuenta.
  - Si se filtrara la base de datos, una contraseña de 4 caracteres se descifra rápido aunque esté en Argon2id.
  - **La cuenta del superadmin**, con acceso a todos los gimnasios y a datos de salud, queda protegida solo por
    su contraseña. ⚖️ Contarle al abogado cómo se protegen los datos de salud.

## Cuándo revisar esta decisión (umbral)

- Un cliente pide MFA o contraseñas más fuertes por contrato.
- Primer incidente con una cuenta (acceso indebido, contraseña adivinada).
- Antes de manejar datos de salud de forma masiva o de pedir alguna certificación.
- Cuando existan las passkeys: ofrecerlas como opción (no reemplazan la contraseña).
