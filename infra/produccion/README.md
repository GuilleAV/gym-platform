# Producción: la plataforma en un servidor (ADR-0011)

Todo lo que corre en el servidor está en esta carpeta. La teoría (qué es un proxy, qué hace el servidor Node) está en
Notion: **Cómo funciona el sistema → Teoría: el proxy reverso y el servidor Node**.

```
Internet ──443──▶ caddy ──/api/*──▶ backend (Spring Boot) ──▶ mysql
                    └──── resto ──▶ frontend (Node, SSR) ──▶ backend
```

## Requisitos

- Un VPS Linux (Ubuntu 24.04 o similar) con 2 vCPU y 4 GB de RAM, Docker y el plugin de Compose.
- Un dominio para el panel (ej. `admin.tu-plataforma.com`) con un registro DNS **A** apuntando a la IP del servidor.
- Cada gimnasio: su dominio (propio o un subdominio tuyo) apuntando a la misma IP.
- El firewall abierto **solo** para 22 (SSH), 80 y 443.

## Primer arranque

```bash
git clone https://github.com/GuilleAV/gym-platform.git && cd gym-platform
cp infra/produccion/.env.example infra/produccion/.env
chmod 600 infra/produccion/.env
nano infra/produccion/.env          # completar: dominios, claves (openssl rand -base64 32), SMTP

DC="docker compose -f infra/produccion/docker-compose.yml"
$DC build
$DC up -d mysql                                        # la primera vez crea gym_platform y sus usuarios
$DC --profile tareas run --rm migrar                   # crea las tablas del catálogo
$DC --profile tareas run --rm -e GYM_TAREA_EMAIL=vos@tu-plataforma.com crear-superadmin   # pide la contraseña
$DC up -d                                              # caddy, frontend y backend
```

Entrá a `https://admin.tu-plataforma.com`: el primer acceso tarda unos segundos (Caddy pide el certificado).
Desde el panel creá el primer gimnasio; su dominio obtiene HTTPS solo la primera vez que alguien entra.

## Cada actualización

```bash
git pull
$DC build
$DC exec respaldos respaldar.sh          # backup ANTES de migrar
$DC --profile tareas run --rm migrar     # catálogo + TODAS las bases de gimnasio. Si falla, NO sigas.
$DC up -d                                # recrea solo los contenedores que cambiaron
```

`migrar` termina con código 1 si algún gimnasio no se pudo migrar: el log dice cuál. Los demás quedan al día. Se puede
volver a correr las veces que haga falta.

## Backups

El contenedor `respaldos` hace un backup **todas las noches** (`GYM_RESPALDO_HORA`, por defecto 03:30). Incluye todas
las bases (el catálogo y una por gimnasio) y las fotos, y lo guarda en dos lugares, cifrado con `GYM_RESPALDO_CLAVE`:

- **local** (`GYM_RESPALDOS_CARPETA`, mejor en otro disco): para restaurar rápido;
- **externo** (`GYM_RESPALDO_EXTERNO`, compatible con S3): por si se pierde el servidor.

Guarda 7 diarios, 4 semanales y 12 mensuales. Los domingos verifica una parte de los datos guardados.

> ⚠️ **Guardá fuera del servidor** (en tu gestor de contraseñas): `GYM_RESPALDO_CLAVE`, `GYM_CLAVE_MAESTRA` y una copia
> del `.env`. Sin la primera no se puede abrir el backup; sin la segunda, el sistema no puede descifrar las claves de las
> bases de los gimnasios.

| Para… | Comando |
|---|---|
| Hacer un backup ahora | `$DC exec respaldos respaldar.sh` |
| Ver los backups | `$DC exec respaldos sh -c 'RESTIC_PASSWORD="$GYM_RESPALDO_CLAVE" restic -r /respaldos snapshots'` |
| Ver qué restauraría (no toca nada) | `$DC --profile tareas run --rm restaurar restaurar.sh local` |

### Restaurar (reemplaza las bases y las fotos actuales)

```bash
$DC --profile tareas run --rm restaurar restaurar.sh local --confirmo     # o "externo"; o un id de instantánea
$DC --profile tareas run --rm migrar      # vuelve a crear los usuarios de MySQL de cada gimnasio y deja todo al día
$DC restart backend
```

En un **servidor nuevo** (se perdió el viejo): seguí "Primer arranque" con el **mismo `.env`**, salteá
`crear-superadmin` y antes de `up -d` restaurá desde `externo`.

La CI prueba todo esto en cada PR: hace un backup, borra la base de un gimnasio, su usuario de MySQL y una foto,
restaura desde el repositorio externo y verifica que el gimnasio vuelva a andar.

## Comandos útiles

| Para… | Comando |
|---|---|
| Ver si todo está sano | `$DC ps` (columna STATUS: `healthy`) |
| Ver los logs del backend | `$DC logs -f --tail=200 backend` |
| Reiniciar una pieza | `$DC restart backend` |
| Entrar a MySQL | `$DC exec mysql mysql -uroot -p` |

## Qué **no** hacer

- `docker compose down -v`: la `-v` borra los volúmenes (bases, fotos y certificados).
- Publicar el puerto de MySQL: la base no tiene que verse desde internet.
- Subir `infra/produccion/.env` a Git o pegar sus claves en un chat.

## Cómo se prueba

La CI corre `probar-despliegue.sh` en cada PR. Levanta todo esto con certificados de prueba y recorre el panel, el
alta de un gimnasio, su HTTPS, la página armada en el servidor, el correo y lo que no tiene que verse desde afuera.
