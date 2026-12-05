#!/bin/bash
# =============================================================================
# Restaurar un backup (ADR-0011 §7). REEMPLAZA las bases y las fotos actuales por las del backup.
#
# Uso:
#   restaurar.sh [local|externo] [instantánea] --confirmo
#     local|externo  de qué repositorio (por defecto: local)
#     instantánea    el id que muestra "restic snapshots" (por defecto: la última)
#   Sin --confirmo solo muestra qué haría.
#
# Después de restaurar: correr la tarea "migrar" (vuelve a crear los usuarios de MySQL de cada gimnasio y deja las
# bases al día) y reiniciar el backend. Ver infra/produccion/README.md.
# =============================================================================
set -euo pipefail
source /usr/local/bin/comun.sh

origen="local"; instantanea="latest"; confirmo="no"
for arg in "$@"; do
  case "$arg" in
    local|externo) origen="$arg" ;;
    --confirmo) confirmo="si" ;;
    *) instantanea="$arg" ;;
  esac
done

: "${GYM_RESPALDO_CLAVE:?Falta GYM_RESPALDO_CLAVE}"
: "${MYSQL_ROOT_PASSWORD:?Restaurar necesita MYSQL_ROOT_PASSWORD (crea y borra bases)}"
export RESTIC_PASSWORD="$GYM_RESPALDO_CLAVE"
if [ "$origen" = "externo" ]; then
  : "${GYM_RESPALDO_EXTERNO:?No hay repositorio externo configurado}"
  export RESTIC_REPOSITORY="$GYM_RESPALDO_EXTERNO"
else
  export RESTIC_REPOSITORY=/respaldos
fi

log "Instantáneas disponibles ($origen):"
restic snapshots --host gimnasio --compact
if [ "$confirmo" != "si" ]; then
  log "No se tocó nada. Para restaurar \"$instantanea\" de verdad, agregá --confirmo."
  exit 0
fi

TRABAJO=$(mktemp -d /tmp/restaurado.XXXXXX)
trap 'rm -rf "$TRABAJO"' EXIT
restic restore "$instantanea" --host gimnasio --target "$TRABAJO" --quiet
log "Bajado el backup $instantanea"

export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
for archivo in "$TRABAJO"/trabajo/bases/*.sql; do
  base=$(basename "$archivo" .sql)
  # Solo nombres conocidos: nada de lo que venga en el backup se usa como SQL sin validar.
  if ! [[ "$base" =~ ^gym_(platform|[0-9]{3,})$ ]]; then
    log "Salteo $archivo: nombre inesperado"
    continue
  fi
  mysql -h mysql -uroot -e "DROP DATABASE IF EXISTS \`$base\`; CREATE DATABASE \`$base\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
  mysql -h mysql -uroot "$base" < "$archivo"
  log "Restaurada $base"
done

# Las fotos: se reemplaza la carpeta entera por la del backup.
find /datos/media -mindepth 1 -delete
cp -a "$TRABAJO/datos/media/." /datos/media/
log "Restauradas las fotos"
log "Listo. Ahora: tarea \"migrar\" y reiniciar el backend."
