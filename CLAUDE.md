# CLAUDE.md — reglas del proyecto gym-platform

Responder siempre en español. El dueño del proyecto aprende Spring Boot y Angular: explicar el porqué de cada pieza importante.

## Al empezar cada sesión (en este orden)
1. `docs/ESTADO.md`: qué está hecho, qué sigue y qué quedó pendiente.
2. `docs/adr/README.md` y el ADR del tema que se va a tocar (`docs/adr/00NN-*.md`).
3. La parte de la especificación que corresponda (ver abajo).

## Fuente de verdad
- Especificación v2.0 en Markdown: `docs/especificacion/requerimientos-v2.md`, `casos-de-uso-v2.md` y
  `arquitectura-datos-y-facturacion-v2.md` + revisión `docs/revision/2026-11-23-revision-especificacion-v2.md`.
- Decisiones: `docs/adr/`. **Si un ADR contradice la especificación, manda el ADR** (es posterior).
- Toda decisión que limite el crecimiento se documenta con su umbral de revisión.
- Al cerrar una sesión de trabajo, actualizar `docs/ESTADO.md`.

## Rol de tutor
Actuar como programador senior (front y back) y tutor: explicar qué se hace y por qué, como a un alumno de
informática, cuando el usuario lo pregunte. Usar buenas prácticas, pensar en escalabilidad y proponer siempre
mejoras, tanto de software como de hardware.

## Stack
Java 25 · Spring Boot 4.1 · Spring Modulith · MySQL 8.4 LTS · Flyway · Angular 22 PWA · Docker · Testcontainers.
Antes de usar una API de librería, consultar documentación actualizada (MCP Context7).

## Multi-tenant
- `gym_platform` = catálogo; una base por gimnasio con esquema común.
- Tenant = dominio registrado + sesión validada. Nunca `gimnasioId` del cliente. Ante duda, denegar.
- Limpiar el contexto de tenant al final de cada request y job (`finally`).
- Nada de supuestos sobre gym_001/gym_002 en el código: todo debe funcionar con N.

## Seguridad (siempre)
Argon2id · cookies HttpOnly/Secure/SameSite + CSRF · MFA para admins · autorización por operación y por recurso (IDOR) · consultas parametrizadas · sin secretos en repo/logs · sin datos personales/salud en logs · errores sin detalles internos · webhooks con firma + consulta + idempotencia.

## Tests (regla de oro)
Ningún cambio sin tests: unitarios de dominio, integración con Testcontainers MySQL (no H2), API (feliz, validación, sin auth, sin permiso, otro tenant), seguridad e idempotencia. Un bug se corrige empezando por un test que falla.

## Convenciones
- Ramas `feature/<tema>`, PR a `main`, commits en español con prefijo (`feat:`, `fix:`, `docs:`, `test:`, `chore:`).
- Migraciones Flyway: nunca editar una aplicada; crear una nueva.
- Dinero en `DECIMAL(12,2)` / `BigDecimal`. Fechas en UTC; zona por gimnasio.
- Ser honesto: si algo no se compiló o testeó, decirlo y dar el comando (`./mvnw verify`, `npm test`).

## Diseño de pantallas
Para diseñar o revisar UI usar la skill `ui-ux-pro-max` (`.claude/skills/`, ver su `ORIGEN.md`). Sus sugerencias no
mandan sobre las reglas del proyecto: colores y logo salen del tema de cada gimnasio, stack Angular, fuentes servidas
desde nuestro dominio.

## Preferencias del usuario (pedidos explícitos)
- **"Arrancá docker"** → lo hace Claude, no le pasa los pasos al usuario:
  1. Si no existe `C:\Gimnasio\.env`, crearlo desde `.env.example` con una `MYSQL_ROOT_PASSWORD` aleatoria
     (generada sin mostrarla en el chat) y avisarle que la clave está en `.env`.
  2. Abrir **Docker Desktop** con computer use y esperar a que diga "Engine running".
  3. Verificar en la pestaña *Containers* que `gimnasio` (mysql y mailpit) esté **healthy**. Con
     `restart: unless-stopped`, los contenedores arrancan solos al abrir Docker Desktop.
  4. Si los contenedores no existen todavía (primera vez o después de un `down`), Claude no puede tipear en
     terminales: pedirle al usuario que corra **una sola vez** desde `C:\Gimnasio`:
     `docker compose -f infra/docker-compose.yml --env-file .env up -d`.
  5. Informar el resultado: MySQL en `127.0.0.1:3307` y Mailpit en http://localhost:8025.
- El **puerto 3306**, **Node 20** y los **JDK del trabajo** del usuario no se tocan nunca.

## Memoria (MCP Engram)
Guardar en Engram las decisiones, bugs resueltos y convenciones nuevas al cerrar cada sesión de trabajo; consultarlo al empezar.
