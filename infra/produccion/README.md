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
# (7B) backup ANTES de migrar
$DC --profile tareas run --rm migrar     # catálogo + TODAS las bases de gimnasio. Si falla, NO sigas.
$DC up -d                                # recrea solo los contenedores que cambiaron
```

`migrar` termina con código 1 si algún gimnasio no se pudo migrar: el log dice cuál. Los demás quedan al día. Se puede
volver a correr las veces que haga falta.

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
