# ADR-0011: Operaciones y despliegue (un servidor con Docker Compose, Caddy, backups y monitoreo)

- **Estado:** Aceptado (2026-12-05)
- **Fecha:** 2026-12-05
- **Decisores:** GuilleAV (dueño del producto: eligió Caddy, backups local + externo y Uptime Kuma), con propuesta
  técnica de Claude
- **Requisitos:** revisión de la especificación §7 (operación antes del primer cliente real)

## Contexto

El sistema corre en una PC de desarrollo. Antes del primer gimnasio real hace falta: un servidor, HTTPS para cada
dominio de gimnasio (pueden ser N y propios), correo de verdad, copias de seguridad que se puedan restaurar,
enterarse si algo se cae, y una forma repetible de actualizar sin perder datos. Todavía no hay VPS ni dominio: todo
tiene que funcionar en cualquier VPS Linux con Docker.

## Decisión

### 1. Un servidor con Docker Compose (`infra/produccion/`)

| Contenedor | Qué hace | Se ve desde internet |
|---|---|---|
| `caddy` | Proxy reverso y HTTPS | Sí: 80 y 443 |
| `frontend` | Servidor Node: SSR de la página pública + archivos de Angular | No |
| `backend` | Spring Boot | No |
| `mysql` | MySQL 8.4, sin puerto publicado | No |
| `migrar`, `crear-superadmin` | Tareas de consola (perfil `tareas`), corren y terminan | No |

Para un piloto de unos pocos gimnasios, un VPS de 2 vCPU y 4 GB alcanza. Kubernetes o varios servidores serían
complejidad sin beneficio hoy.

### 2. Caddy con HTTPS "a pedido"

La primera vez que alguien entra por un dominio, Caddy pide su certificado a Let's Encrypt. Antes pregunta al backend
(`GET /api/panel/tls/permitido?domain=`) si es el panel o un gimnasio **activo**: así nadie puede hacernos pedir
certificados para dominios ajenos. Un gimnasio nuevo con dominio propio anda sin tocar la configuración. Esa pregunta
viaja por la red interna (el backend tiene como alias el nombre del panel) y el Caddyfile la bloquea desde internet.

### 3. Detrás del proxy

- El backend usa `server.forward-headers-strategy=native`: la IP real del visitante (para los límites de intentos) y el
  `https://` (para los enlaces de los correos) salen de `X-Forwarded-*`, que Tomcat solo acepta de IPs internas. Caddy
  reemplaza esos encabezados si los manda el visitante.
- El header `Host` se conserva de punta a punta: decide el gimnasio, como siempre.

### 4. Migraciones como paso del despliegue

- La web arranca con `GYM_MIGRAR_AL_INICIAR=false`.
- La tarea `migrar` (`--gym.tarea=migrar`) migra el catálogo y **todas** las bases de gimnasio.
- **Bug corregido:** antes, las bases solo se migraban al crearse el gimnasio. Uno creado desde el panel se quedaba con
  el esquema viejo al actualizar el sistema.
- Orden de cada actualización: backup → `migrar` → reiniciar la web. Si `migrar` falla en un gimnasio, sigue con los
  demás y termina con código 1.

### 5. Tu cuenta sin pasar por la web

La tarea `crear-superadmin` crea la cuenta del superadmin en una instalación nueva. La contraseña se escribe en la
consola, sin mostrarse, y no pisa una cuenta existente.

### 6. Correo real por SMTP

Se usa cualquier proveedor (Brevo, Amazon SES, el del dominio) con usuario y clave por STARTTLS. El remitente tiene que
ser de un dominio con SPF y DKIM.

### 7. Backups (paso 7B)

- **restic** en un contenedor propio (`infra/produccion/respaldos/`): cifra, deduplica y comprime. Cada noche solo viaja
  lo que cambió.
- `mysqldump --single-transaction` de cada base (el catálogo y `gym_NNN`, sin listas fijas: funciona con N), más la
  carpeta de fotos.
- Dos repositorios con la misma clave: **local** (otro disco) y **externo** compatible con S3.
- Política: 7 diarios, 4 semanales y 12 mensuales. `check` parcial los domingos.
- Usuario de MySQL `gp_respaldo` de **solo lectura**. El contenedor recibe solo sus claves, no todo el `.env`.
- **Restaurar** reemplaza bases y fotos. Después, `migrar` vuelve a crear los usuarios de MySQL de cada gimnasio, que no
  están en los volcados, con su clave guardada en el catálogo.
- Fuera del servidor hay que guardar `GYM_RESPALDO_CLAVE`, `GYM_CLAVE_MAESTRA` y el `.env`.
- La CI prueba el ciclo completo: backup, desastre, restauración desde el externo y verificación.

### 8. Monitoreo (paso 7C)

- **Monitoreo:** Uptime Kuma en el mismo servidor, con avisos por correo o Telegram.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| nginx | Con N dominios propios, los certificados se manejan aparte (certbot) y la configuración cambia en cada alta. |
| Kubernetes / varios servidores | Complejidad y costo sin beneficio para un piloto. |
| Migrar al arrancar en producción | Un error de migración deja la web a medio arrancar y no da lugar al backup previo. |
| Certificado comodín (`*.plataforma.com`) | No cubre dominios propios de los gimnasios y exige DNS por API. |

## Consecuencias

- **Positivas:**
  - Un `docker compose up` levanta todo.
  - Un gimnasio nuevo tiene HTTPS solo.
  - La CI levanta la plataforma entera y la recorre por HTTPS en cada PR.
- **Negativas / riesgos:**
  - Un solo servidor es un punto único de falla: los backups externos lo mitigan, pero restaurar lleva tiempo.
  - Las credenciales del aprovisionador están en la web, porque el panel crea gimnasios. Es una desviación del
    ADR-0002 §3, aceptada.

## Cuándo revisar esta decisión (umbral)

- Más de ~30 gimnasios, o la CPU del servidor arriba del 70 % sostenido → separar MySQL a su propio servidor.
- Un cliente exige alta disponibilidad → segundo servidor con réplica de MySQL y balanceo.
- Let's Encrypt limita certificados (más de 50 dominios nuevos por semana) → revisar el emisor.
