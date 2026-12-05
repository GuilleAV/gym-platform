#!/bin/bash
# =============================================================================
# Un backup completo (ADR-0011 §7): todas las bases (catálogo + una por gimnasio) y las fotos, a cada repositorio
# configurado (local y externo), cifrado con GYM_RESPALDO_CLAVE. Después borra los viejos según la política.
#
# Uso: docker compose -f infra/produccion/docker-compose.yml run --rm respaldos respaldar.sh
# (el servicio "respaldos" lo corre solo todas las noches; ver bucle.sh)
# =============================================================================
set -euo pipefail
source /usr/local/bin/comun.sh

: "${GYM_RESPALDO_CLAVE:?Falta GYM_RESPALDO_CLAVE (la clave que cifra los backups)}"
: "${GP_RESPALDO_DB_PASSWORD:?Falta GP_RESPALDO_DB_PASSWORD}"
export RESTIC_PASSWORD="$GYM_RESPALDO_CLAVE"
export MYSQL_PWD="$GP_RESPALDO_DB_PASSWORD"   # por variable y no como -p<clave>: no aparece en la lista de procesos

# Carpeta fija (no al azar): las rutas dentro del backup quedan siempre iguales, /trabajo/bases y /datos/media, y
# restic deduplica mejor.
TRABAJO=/trabajo
rm -rf "$TRABAJO/bases"
mkdir -p "$TRABAJO/bases"
trap 'rm -rf "$TRABAJO/bases"' EXIT

# --- 1. Volcar cada base -----------------------------------------------------------------------------
# --single-transaction: una foto coherente de cada base SIN frenar la app (InnoDB). Si alguien inscribe a un alumno
# mientras tanto, o entra entero o no entra; nunca a medias.
cantidad=0
for base in $(listar_bases gp_respaldo); do
  mysqldump -h mysql -u gp_respaldo --single-transaction --quick --no-tablespaces --set-gtid-purged=OFF \
    --skip-dump-date --hex-blob "$base" > "$TRABAJO/bases/$base.sql"
  cantidad=$((cantidad + 1))
done
log "Volcadas $cantidad bases"
if [ "$cantidad" -eq 0 ]; then
  log "ERROR: no se encontró ninguna base para respaldar"
  exit 1
fi

# --- 2. Subir a cada repositorio ---------------------------------------------------------------------
fallas=0
while read -r repo; do
  nombre=$(nombre_repo "$repo")
  export RESTIC_REPOSITORY="$repo"
  # La primera vez, el repositorio no existe: se crea (cifrado con la clave).
  if ! restic cat config >/dev/null 2>&1; then
    log "Creando el repositorio $nombre"
    restic init >/dev/null
  fi
  if restic backup --quiet --host gimnasio --tag automatico "$TRABAJO/bases" /datos/media; then
    # Política: 7 diarios, 4 semanales y 12 mensuales. "prune" libera el espacio de lo que se olvidó.
    restic forget --quiet --host gimnasio --keep-daily 7 --keep-weekly 4 --keep-monthly 12 --prune
    # Los domingos, además, verifica una parte de los datos (detecta archivos dañados en el destino).
    if [ "$(date +%u)" = "7" ]; then
      restic check --quiet --read-data-subset=5%
    fi
    log "Backup $nombre: listo"
  else
    log "ERROR: falló el backup $nombre"
    fallas=$((fallas + 1))
  fi
done < <(repositorios)

if [ -z "${GYM_RESPALDO_EXTERNO:-}" ]; then
  log "AVISO: sin repositorio externo (GYM_RESPALDO_EXTERNO). Si se pierde el servidor, se pierden también los backups."
fi

# --- 3. Avisar al monitoreo (paso 7C) ----------------------------------------------------------------
# Uptime Kuma ("push"): si no recibe el aviso de que salió bien, te avisa a vos. Así un backup que dejó de correr
# no pasa desapercibido.
if [ -n "${GYM_RESPALDO_AVISO_URL:-}" ] && command -v curl >/dev/null; then
  estado=$([ "$fallas" -eq 0 ] && echo up || echo down)
  curl -fsS -m 10 "${GYM_RESPALDO_AVISO_URL}?status=${estado}&msg=bases-${cantidad}" >/dev/null || log "No se pudo avisar al monitoreo"
fi

exit $fallas
