# Estado del proyecto gym-platform

> **Leer esto primero al empezar cada conversación nueva.** Se actualiza al cerrar cada sesión de trabajo.

**Última actualización:** 04/12/2026 · **Fase actual:** Fase 0 — ADR-0008: ingreso con contraseña y sin MFA, 0.7 suite de aislamiento en `main` (PR #24); paso 2 (panel del superadmin): 2A en `main` (PR #25); 2B en `main` (PR #26); 2C en `main` (PR #27); 2D, "Entrar a Gym X", en PR #28

---

## Hecho

- [x] Revisión técnica de la especificación v2.0 → `docs/revision/2026-11-23-revision-especificacion-v2.md`.
- [x] Repo git local en `C:\Gimnasio`, estructura base, CLAUDE.md, ADRs, MCP Context7.
- [x] **Paso 0.1 — CERRADO (23/11/2026)**:
  - **ADR-0001** con versiones exactas: Spring Boot 4.1.2, Java 25 (Temurin 25.0.5.1), MySQL 8.4.13, Angular 22.3.0, Node 24 LTS (sigue *Propuesto*).
  - **ADR-0004** (Aceptado): fotos y videos en el **disco del mismo servidor**, detrás de la interfaz `AlmacenamientoArchivos`; originales + versiones WebP; claves (no URLs) en la base. MinIO descartado (archivado en feb. 2026).
  - `infra/docker-compose.yml`: MySQL 8.4.13 (127.0.0.1:**3307**) y Mailpit 1.34.0 (SMTP 1025, web 8025). Los dos **healthy** en Docker Desktop.
  - `backend/`: Boot 4.1.2 + Maven Enforcer + **aviso de disco al 85 %** (`com.gimnasio.monitoreo`: cada 15 min, correo y log, recordatorio cada 24 h, histéresis de 5 puntos). **31 tests unitarios pasan** en IntelliJ 2025.2.6.
  - `frontend/`: Angular 22.3.0 con Node 24 vía fnm. Tests, build y `npm start` funcionan en Windows.
  - Tests guardianes del compose: imágenes con versión exacta, puertos solo en 127.0.0.1, compose = pom.
  - Consola y correos en UTF-8 (`backend/.mvn/jvm.config`).

- [x] **Flujo de trabajo con CI (23/11/2026):** Claude trabaja en una copia del repo en la nube, sube ramas y
  lee la CI de GitHub Actions (Docker + Testcontainers) hasta dejarla en verde. El usuario hace `git pull`.
  Para poder subir, Claude tiene que adjuntar el repo con permiso de escritura (`add_repo` con `push`). Desde la
  carpeta `C:\Gimnasio` conectada **no** se puede hacer push (el entorno lo bloquea). En la nube no hay JDK 25 ni
  Docker: el backend solo se compila y testea en la CI.
  **Nada se mergea a `main` sin el OK del usuario.**
- [x] **Paso 0.3 — PR #2 (CI ✅):** `gym_platform` con Flyway (`gimnasio`, `gimnasio_dominio`, `gimnasio_conexion`,
  `secreto`), script `infra/mysql/init/01-plataforma.sh` (usuarios `gp_app` solo DML y `gp_aprovisionador`).
- [x] **Paso 0.4 — PR #3 (CI ✅):** resolución del gimnasio por dominio (`FiltroResolucionGimnasio`,
  `ContextoGimnasio` con `ScopedValue`), 404 genérico si el dominio no existe, `GET /api/gimnasio`.
- [x] **Paso 0.5 — PR #4 (CI ✅):** alta automática idempotente (`ServicioAprovisionamiento`): base `gym_NNN`,
  usuario `gym_NNN_app` (solo DML sobre su base), clave cifrada AES-256-GCM (`GYM_CLAVE_MAESTRA`), pools HikariCP
  por gimnasio con cierre por inactividad (Caffeine), `BaseDelGimnasio`, perfil `demo`. 98 tests.
  - Bug aprendido: en `GRANT`, `_` en el nombre de la base es comodín → se escapa (`gym\_033`).
  - Pendiente técnico: Spring 7 no traduce el error 3819 (CHECK) a `DataIntegrityViolationException`; resolverlo
    cuando haya capa de API con validaciones (0.6+). Migrar automáticamente las bases existentes al arrancar.
- [x] **Paso 0.6 — PR #8 (CI ✅):** módulo `identidad`. Usuarios en la base de cada gimnasio (V2), Argon2id
  (OWASP: 19 MiB, t=2, p=1), Spring Session JDBC en la base del gimnasio actual, cookie `__Host-SESION`
  configurada en código (Boot 4 no aplicaba `server.servlet.session.cookie.*` a Spring Session: lo detectó
  SesionIT), CSRF SPA con `__Host-XSRF-TOKEN`, endpoints `/api/sesion/*`. Pantalla Angular mínima de login
  (proxy sin cambiar Host + `allowedHosts: .localhost`). 121 tests backend + 6 frontend.
  - Desvío menor del ADR-0002: la tabla de atributos se llama `sesion_ATTRIBUTES` (la impone Spring Session).
  - Pendiente 0.6b: MFA de admins (ADR-0003), límite de intentos, invitación por correo, vencimiento absoluto de 12 h.
- [x] **ADR-0001 y ADR-0003 aceptados — PR #11 (23/11/2026):** el dueño aprobó el stack y decidió que el
  **superadmin tiene acceso total a todos los gimnasios, sin aprobación**. Se mantienen MFA obligatorio,
  auditoría append-only e ingreso por token canjeado en el dominio del gimnasio. ⚖️ Validar contrato/privacidad con abogado.
- [x] **Paso 0.6b parte 1 — PR #12 (CI ✅):** límite de intentos de ingreso (V3 `intento_ingreso`, por cuenta 5 y
  por IP 20, bloqueo 1-2-4-8 min con tope 15, 429 + Retry-After sin comparar la clave, correo e IP como SHA-256)
  y vencimiento absoluto de sesión a las 12 h (`FiltroVencimientoAbsoluto`). Parámetros en `gym.seguridad.*`.
  Angular muestra el tiempo de espera. `AprovisionamientoIT` ya no tiene la versión del esquema escrita a mano.
  - Pendiente deploy: `server.forward-headers-strategy` detrás de un proxy inverso (si no, todas las IPs son la del proxy).
- [x] **Paso 0.6b parte 2 — PR #13 (CI ✅) · ADR-0005:** roles como datos (`rol` con campo `mfa`, `usuario_rol` N a N;
  4 iniciales: ADMINISTRADOR y RECEPCION con MFA). Decisión del dueño: MFA sí/no **por rol y por gimnasio**, sin
  "opcional"; solo el superadmin lo cambia (`ServicioRoles`, sin endpoint HTTP todavía); MFA del superadmin
  configurable con correo de aviso (se programa con la identidad de plataforma). TOTP RFC 6238 propio (Spring
  Security 7 no trae TOTP), ingreso en dos pasos (`/api/sesion/mfa/*`), 10 códigos de recuperación (Argon2id),
  secreto cifrado vía `CifradoDeDatos`. `MfaIT` 16 casos.
  - Pendiente: pantallas de Angular para el MFA (QR, código, códigos de recuperación). Los usuarios de demo no tienen roles.
- [x] **Pantallas de MFA en Angular — PR #14:** `PasoCodigoMfa` (código de la app o de recuperación),
  `PasoConfigurarMfa` (QR + clave manual en grupos de 4) y `CodigosRecuperacion` (copiar, descargar .txt, no se
  sigue sin confirmar que se guardaron). QR con `qrcode` 1.5.4 cargado en diferido (chunk aparte de ~8 kB) detrás
  del token `GENERADOR_QR` (reemplazable en tests). Estilos base movidos a `styles.scss`. 16 tests de Angular.
- [x] **ADR-0006 + ingreso con código por correo (backend) — PR #15:** decisión del dueño: lo más simple para los
  usuarios. Código por correo como base, passkey como mejora (siguiente), contraseña opcional; el código por correo
  es un solo factor (roles con MFA piden además la app). V5 `codigo_ingreso` (SHA-256, 10 min, 5 intentos, 1 por
  minuto y 5 por hora por usuario; siempre 202). Módulo nuevo `notificaciones` (`Correos`, SMTP asíncrono con hilos
  virtuales). `FinalizadorDeIngreso.trasPrimerFactor` unifica contraseña y código. Tests: `CodigoPorCorreoIT`
  (14 casos), `CorreosSmtpIT` (Mailpit real).
  - Pendiente: captcha en formularios públicos; outbox para correos críticos.
- [x] **Pantalla de ingreso por correo — PR #16:** la primera pantalla pide solo el correo (`PasoCorreo`), después el
  código (`PasoCodigoCorreo`, reenvío con cuenta regresiva de 60 s) o la contraseña (`PasoClave`, con botón para
  mostrarla). `App` solo orquesta los pasos. `SesionService.primerFactor` unifica contraseña y código. 24 tests.
  - Entorno de Claude: sin JDK 25 ni Maven Central; la CI corre al **abrir el PR**, no con el push.
- [x] **ADR-0007 + inscripción en el mostrador (backend) — PR #17:** decisiones del dueño: aprobación configurable
  por gimnasio (`SIMPLE` por defecto / `COMPLETO`), mostrador primero, solo ADMINISTRADOR y RECEPCION, invitación de
  7 días, correo opcional (sin correo: inscripto sin cuenta, PIN del kiosco a futuro), menores con responsable.
  V6: `alumno` (ficha, separada de `usuario`), `inscripcion`, `invitacion` (SHA-256, token en el fragmento `#t=`),
  `configuracion_gimnasio`, `auditoria`; la contraseña deja de ser obligatoria. Primera autorización por rol
  (roles → `ROLE_<codigo>`). `BaseDelGimnasio.enTransaccion`. Módulos `inscripcion` y `auditoria`. `InscripcionMostradorIT` (17).
- [x] **Completar la ficha — PR #18:** por invitación (`/api/invitacion/abrir` → sesión de ficha sin autenticar, 2 h;
  borrador; enviar) y en el mostrador (`/api/inscripciones/{id}/ficha`). V7: datos del responsable para menores y
  documentos legales **versionados** (`documento_legal`, `aceptacion_documento` con medio, quién aceptó y quién
  registró; textos de ejemplo ⚖️). Al enviar: modo SIMPLE → alumno y cuenta ACTIVOS con rol ALUMNO; COMPLETO →
  EN_REVISION. `FichaIT`, `DatosFichaTest`.
  - Pendiente: bandeja de aprobación del modo COMPLETO, formulario público con captcha, apto físico y salud
    (configurables por gimnasio), quitar UPDATE/DELETE sobre `auditoria`.
- [x] **Pantallas de inscripción — PR #19:** rutas de Angular (`App` pasa a ser el marco con `<router-outlet>`):
  `/` (`PaginaInicio`, el ingreso; el personal ve "Ir a recepción"), `/invitacion` (lee el token del fragmento y lo
  borra de la barra) y `/recepcion` (guard `soloPersonal`: inscribir, fichas pendientes, reenviar, completar ficha),
  las dos últimas en diferido. `FormularioFicha` compartido entre invitación y mostrador. `/api/sesion/yo` devuelve
  los roles (solo para menús). 44 tests de Angular.
- [x] **Demo con roles — PR #20:** los usuarios de demo (`gym.demo.usuarios[].roles`) reciben ADMINISTRADOR: entran a
  `/recepcion` y, como el rol tiene MFA, la primera vez configuran la app de códigos. `UsuariosDemoTest`.
- [x] **Mergeados en `main` (23/11/2026):** PRs #1 (0.2), #2 (0.3), #3 (0.4), #4 (0.5).
- [ ] **Dependabot:** #5 acciones (CI ✅), #6 Spring Boot 4.2 + Modulith 2.2 + Maven 3.10 (CI ✅, requiere
  actualizar ADR-0001), #7 TypeScript 7 (CI ❌: Angular 22 no lo soporta → cerrar e ignorar mayores de TS).
- [x] **Paso 0.2 — mergeado** (rama `feature/paso-0-2`, sin mergear):
  - Spring Modulith **2.1.1** (BOM en el pom) + `ModularidadTest`: `verify()` (límites y ciclos), guardia
    anti-"verificación en vacío" y diagramas PlantUML en `target/spring-modulith-docs`.
  - `.github/workflows/ci.yml`: backend (`./mvnw verify` con Testcontainers) y frontend (`npm ci`, tests, build)
    en paralelo, permisos mínimos, cancelación de corridas viejas, reportes si falla.
  - `.github/dependabot.yml`: maven, npm (Angular agrupado), github-actions y docker-compose (MySQL fijo en 8.4).
  - ADR-0001: Maven 3.9.14 y Spring Modulith 2.1.1 fijados.
  - **Falta:** generar el Maven Wrapper en IntelliJ, correr `verify` y (con el repo en GitHub) ver la CI en verde.

## Pendiente del usuario

> Las notas personales y de la PC están en `docs/privado/notas-personales.md` (fuera de Git).

- [ ] **Confirmar el stack:** Java 25 LTS, Spring Boot 4.1, MySQL 8.4 LTS, Angular 22. Si se aprueba, ADR-0001 pasa a **Aceptado**.
- [ ] **Decidir el MVP:** ¿pasar el "comercial mínimo + caja de recepción" a la Fase 1? (ver revisión §2.1).
- [ ] **Copiar los 3 `.docx` originales** a `docs/especificacion/`.
- [ ] **MCP Engram:** instalado pero todavía no aparece en Claude (detalle en las notas privadas).
- [ ] **Crear el repo privado `gym-platform` en GitHub** (vacío, sin README) y hacer:
  ```powershell
  cd C:\Gimnasio
  git remote add origin https://github.com/GuilleAV/gym-platform.git
  git push -u origin main
  ```

## Decisiones abiertas (bloquean la Fase 0, ver revisión §3)

> **ADR-0002 ACEPTADO (23/11/2026)** → `docs/adr/0002-sesiones-secretos-y-conexiones-por-tenant.md`.
> Cubre las decisiones 1 a 4. Cambio respecto de la revisión: los secretos generados por el alta
> automática van **cifrados en `gym_platform`** (AES-256-GCM, clave maestra fuera de la base), porque
> con solo variables de entorno el alta automática no puede funcionar sin reiniciar la app.
> **ADR-0003 redactado (Propuesto)** → `docs/adr/0003-superadministrador-y-sesion-de-soporte.md` (decisión 5,
> sesión de soporte con aprobación del gimnasio, modo emergencia, recuperación del único admin).
> Falta: que el usuario apruebe ADR-0003. Con eso arranca el paso 0.3.

| # | Decisión | Propuesta | ADR |
|---|---|---|---|
| 1 | Dónde viven las sesiones | Spring Session JDBC en la base de cada tenant | 0002 |
| 2 | Gestor de secretos | Variables de entorno / Docker secrets ahora; Vault en SaaS productivo | 0002 |
| 3 | Usuario de BD de aprovisionamiento | Credencial separada, solo para el job de alta | 0002 |
| 4 | Pools por tenant | HikariCP de 3 a 5 conexiones, mínimo 0 y desalojo de inactivos; revisar a ~50 tenants | 0002 |
| 5 | Rol del superadmin | Plantillas desde la plataforma + "sesión de soporte" auditada dentro del tenant | 0003 |

## Próximo paso (empezar acá en la próxima sesión)

**Al arrancar:** leer este archivo y el `CLAUDE.md`, y decirle al usuario "arrancá docker" si hace falta la base.

1. **Verificar los tests de integración** (no se confirmó al cerrar el 0.1): con Docker abierto, en IntelliJ →
   Maven → Lifecycle → `verify`. Tienen que pasar `MysqlVersionIT` y `CorreoNotificadorAlertasIT`.
   Si fallan, es lo primero que se corrige.
2. **Cerrar el paso 0.2** (rama `feature/paso-0-2`):
   - Generar el wrapper en IntelliJ: Maven → *Execute Maven Goal* → `mvn -N wrapper:wrapper -Dmaven=3.9.14 -Dtype=only-script`
     (con `backend` como proyecto). Claude lo commitea y marca `mvnw` como ejecutable (`git update-index --chmod=+x`).
   - `verify` en IntelliJ: tienen que pasar `ModularidadTest`, `MysqlVersionIT` y `CorreoNotificadorAlertasIT`.
   - Subir a GitHub, abrir PR a `main`, ver la CI en verde. Activar *Dependabot alerts* y *branch protection* en `main`.
3. **Antes del 0.3:** redactar ADR-0002 (sesiones, secretos, usuario de aprovisionamiento, pools) y ADR-0003 (superadmin). Son las decisiones abiertas de la tabla de arriba.

Plan completo de la Fase 0:

| Paso | Contenido | Estado |
|---|---|---|
| 0.1 | docker-compose (MySQL, Mailpit), versiones fijadas, almacenamiento (ADR-0004), aviso de disco | ✅ cerrado |
| 0.2 | Maven Wrapper + Spring Modulith + CI en GitHub Actions + Dependabot | 🔨 en curso |
| 0.3 | Base `gym_platform` con Flyway (gimnasio, dominio, conexión) | |
| 0.4 | Resolución del tenant (dominio → base), con limpieza del contexto | |
| 0.5 | Aprovisionamiento idempotente de gym_001 y gym_002 | |
| 0.6 | Spring Security: Argon2id, sesión en cookie, CSRF | |
| 0.7 | Suite de aislamiento entre tenants (rompe el build si falla) | ✅ PR #24: `AislamientoEntreGimnasiosIT` |
| 2A | Panel: cuenta del superadmin e ingreso en `admin.localhost` (ADR-0003) | ✅ PR #25: `PanelSesionIT`. Pendiente: comando de consola `crear-superadmin` |
| 2B | Alta de gimnasios desde el panel + invitación del primer administrador | ✅ PR #26: módulo `panel`, `InvitacionesDePersonal` (V9), `/api/bienvenida/*`, `AltaDeGimnasiosIT`. Pendiente: reenviar la invitación y reintentar un alta que falló a medias |
| 2C | Pantallas del panel y "Elegí tu contraseña" | ✅ PR #27: `PaginaPanel` (diferida con `@defer`), `/bienvenida`, 54 tests de Angular |
| 2D | "Entrar a Gym X" (token de 60 s canjeado en el dominio del gimnasio) | ✅ PR #28: catálogo V3 `acceso_superadmin`, `AccesosDeSuperadmin`, `/api/soporte/canjear`, `EntrarAGimnasioIT`, `/soporte` y aviso fijo |
| 3 | Alta de personal: el administrador invita (cualquier rol activo menos ALUMNO), lista y reenvía | ✅ PR #29: `ServicioPersonal`, `/api/personal`, `PersonalIT`, pantalla `/personal`. Pendiente: dar de baja a alguien del personal y cambiarle el rol |
| 4A | Fotos (ADR-0004): subir, procesar en segundo plano (original limpia + 320/800/1600) y servir | ✅ PR #30: módulo `multimedia`, V10 (`media`, `media_variante`, rol DISENADOR), `MediaIT` y unitarios |
| 4B | Pantalla de fotos para el diseñador | ✅ PR #31: `/fotos` (subir varias, estado, miniaturas, borrar con confirmación), acceso "Fotos de la página", 81 tests de Angular |
| 5A | Página pública, backend (ADR-0009): bloques, borrador / publicar / historial, tema, permisos | ✅ PR #33: módulo `pagina`, V11, `ContenidoTest`, `PaginaIT`; fotos en uso no se borran |
| 5B | Página pública en Angular; el ingreso pasa a `/ingresar` | ✅ PR #34: `VistaPagina` + 8 bloques, tema con variables CSS, portada mínima, `srcset`, 92 tests de Angular |
| 5C | Editor del diseñador | ✅ PR #35: `/pagina` (bloques: campos, ordenar, prender/apagar, agregar, quitar; fotos de la galería; errores por bloque; vista previa con `VistaPagina`; publicar; historial), 101 tests de Angular |
| 5D-1 | Diseñadores de la plataforma (invitación, asignación de gimnasios, entran solo a diseñar) y colores/logo para el superadmin en el editor | PR #36: catálogo V4, `DisenadoresDePlataforma`, `DisenadoresDePlataformaIT`, sección en el panel, 106 tests de Angular |
| 5D-2 | La página pública se arma en el servidor (SSR) con etiquetas para compartir (Open Graph) | PR #37: `@angular/ssr`, `server.ts` con precarga sin cookies, hidratación, `probar-ssr.mjs` en la CI, 115 tests de Angular |
| 6A | Inscripción pública, backend (ADR-0010): ALTCHA, campo trampa, límite por IP, confirmar el correo, bandeja aprobar/rechazar | PR #38: gimnasio V12, `Altcha`, `SolicitudesWeb`, `InscripcionPublicaIT`, `AltchaTest` |
| 6B | Inscripción pública, pantallas: formulario con ALTCHA, confirmación y bandeja en la recepción | PR #39: `/inscripcion`, `/inscripcion/confirmar`, `BandejaSolicitudes`, botón de la portada, 129 tests de Angular |
| 7A | Producción: imágenes Docker, Compose con Caddy (HTTPS a pedido), tareas `migrar` y `crear-superadmin`, correo SMTP real, prueba de despliegue en la CI | PR #40: ADR-0011, `infra/produccion/`, `OperacionesIT`, job "Despliegue" |
| 7B | Backups con restic (local + externo S3), cifrados, con restauración probada en la CI; `migrar` recrea los usuarios de MySQL | PR #41: `infra/produccion/respaldos/`, `gp_respaldo`, `OperacionesIT` |
| 7C | Monitoreo (Uptime Kuma) y guía del primer despliegue | |
| Demo | Contenido de ejemplo del perfil demo (página con ilustraciones propias, alumnos, solicitudes) y usuarios de recepción y diseño | PR #42: `operaciones/demo/ContenidoDemo`, `ContenidoDemoIT` |
| F1-1 | Catálogo de ejercicios (ADR-0012): 81 de fábrica con músculos, propios del gimnasio, buscar, ocultar | ✅ PR #43: módulo `entrenamiento`, gimnasio V13, `EjerciciosIT`, `/ejercicios` |
| F1-2 | Rutinas versionadas por alumno: borrador → publicada → anterior; editor del profesor en /rutinas | ✅ PR #44 |
| F1-3 | El alumno entrena: /entrenar (empezar un día), registra series con bloqueo optimista y descanso; /progreso con gráfico; el profesor ve el progreso | ✅ PR #45 |
| F1-4 | Videos de YouTube/Vimeo dentro de la app (sin cookies, se cargan al tocar); el backend solo acepta enlaces a un video | ✅ PR #46 |
| F1-5 | Profesores: postulación desde la web (/postulacion, mismo antirrobots), aprobar = invitar con rol Profesor; ficha en /profesores y /mi-perfil (ADR-0013) | ✅ PR #47 |
| F1-6 | Gestión de alumnos: /alumnos (búsqueda paginada), editar ficha, baja y reactivar; revisión final en /recepcion (ADR-0014) | ✅ PR #48 |
| F1-7 | App instalable (PWA): manifiesto e íconos por gimnasio, service worker, aviso de versión nueva, botón "Instalar" (ADR-0015) | ✅ PR #49 |
| F1-8 | Kiosco: tablet enrolada y revocable, PIN de 6 dígitos con bloqueo, "Entré", tablero con alias y consentimiento, rutina y series con autorización temporal, sincronización (ADR-0016) | ✅ PR #50 |
| D-1 | Diseño profesional (ADR-0017): tokens por gimnasio con contraste automático, modo oscuro (V18), encabezado y pie de la página en los formularios, menú lateral / pestañas, inicio por rol, mapa muscular SVG, gimnasio demo DARE (dare.localhost) | PR #57 |
| F2-1A | Planes e historial de precios (ADR-0018): MENSUAL / PAQUETE, precio con vigencia sin aumentos retroactivos, cancelar un aumento programado, desactivar; ver ADMINISTRADOR y RECEPCION, cambiar solo ADMINISTRADOR | PR #60: gimnasio V19, módulo `comercial`, `PlanesIT`, `HistorialDePreciosTest`, `DatosPlanTest` |
| F2-1B | Pantalla /planes (solo administrador): lista con precio de hoy y aumento programado, alta de mensual o paquete con montos a la argentina ("30.000,50"), errores al lado de cada campo, historial, programar y cancelar aumentos, editar, desactivar con segundo clic; opción "Planes y precios" en el menú | PR #61: `PaginaPlanes`, `PlanesService`, 14 tests de Angular (264 en total) |
| F2-2 | Membresías (ADR-0018 paso 2): asignar plan al alumno desde su ficha (recepción y administración), un solo mensual a la vez, cambiar de plan (cierra el actual el día anterior), paquetes que se suman y vencen solos, terminar/anular, la baja del alumno cierra su mensual; el primer precio de un plan nuevo puede regir desde el primero del mes | PR #62: gimnasio V20, `Membresias`, `Periodo`, `PlanDelAlumno`, `MembresiasIT`, `PeriodoTest` |
| F2-3 a 7 | Cobros (ADR-0018): cuotas (día de generación, precio copiado, una por alumno y mes, job de madrugada y botón), cuenta corriente como libro que solo crece, cobros manuales con efectivo/transferencia/Mercado Pago/débito/crédito (idempotentes, imputación FIFO, saldo a favor, comprobante único), recargo escalonado fijado en el primer pago si vino después del vencimiento, recargo por medio, bonificaciones manuales, ingreso tardío (0 = apagado), anulación (admin), caja por turno con arqueo, bloqueo por deuda en el kiosco (configurable), entrada manual de recepción; pantallas: cuenta y cobro en la ficha, /caja, /cobros; datos de demo | PR #63: gimnasio V21, `Cuotas`, `Libro`, `Cobros`, `Caja`, `Bonificaciones`, `CuentaCorriente`, `ReglaDeAcceso`, `CobrosIT`, `ReglasDeCobroTest`, `CobrosDemo` |

## Entorno

- Windows. Proyecto en `C:\Gimnasio`.
- MySQL del proyecto en el puerto **3307** (el 3306 es del trabajo del usuario: no tocarlo).
- Node del trabajo: 20.19 (por defecto). El proyecto usa Node 24 vía **fnm** (`.nvmrc`).
- Java: el JDK 25 lo maneja IntelliJ (`~/.jdks/temurin-25.0.5.1`); no cambiar `JAVA_HOME` global.
- Docker Desktop con poca RAM asignada: no sumar contenedores sin necesidad. Hay contenedores ajenos al proyecto: no tocarlos.
- DBeaver: conexión "gym-platform DEV (3307)" a `127.0.0.1:3307` (con `allowPublicKeyRetrieval=true`).
- GitHub: usuario `GuilleAV`.
- Identidad git del repo: `GuilleAV <GuilleAV@users.noreply.github.com>`.
- [x] **ADR-0008: ingreso con contraseña, sin MFA — PR #22 (backend):** decisión del dueño tras probar el sistema:
  entrar con correo y contraseña, igual para todos; contraseña de 4 a 128 caracteres, sin reglas ni lista de
  prohibidas (Argon2id); el código por correo solo para "Olvidé mi contraseña" (`/api/sesion/clave/olvide` y
  `/restablecer`, que además cierra las sesiones viejas); la persona elige su contraseña al completar la ficha;
  "recordarme" lo hace el navegador; sin MFA (se borran TOTP, `MfaController`, `IngresoPendiente`, `CifradoDeDatos`;
  V8 borra `usuario_mfa`, `codigo_recuperacion` y `rol.mfa`); sesión de 2 h sin uso (máximo 12 h). Reemplaza el MFA
  del ADR-0003/0005 y el ingreso con código del ADR-0006. `RecuperacionClaveIT`.
- [x] **ADR-0008: pantallas — PR #23 (frontend, mergear junto con #22):** ingreso con correo + contraseña
  (`PasoClave`, con `autocomplete` para que el navegador la guarde), "Olvidé mi contraseña" (`PasoOlvide` →
  `PasoRestablecer`, reenvío con cuenta regresiva) y sección "Tu contraseña" en la ficha por invitación. Se borran
  las pantallas del MFA y del ingreso con código, y la librería `qrcode` (después del merge: `npm ci`). 37 tests.
