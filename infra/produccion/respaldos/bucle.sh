#!/bin/bash
# Corre respaldar.sh todos los días a la hora GYM_RESPALDO_HORA (HH:MM, en la zona TZ del contenedor).
# Un contenedor con un bucle y no un cron del servidor: todo lo que hace falta queda dentro de docker compose.
set -uo pipefail
source /usr/local/bin/comun.sh
HORA="${GYM_RESPALDO_HORA:-03:30}"
log "Backups programados todos los días a las $HORA ($(cat /etc/timezone 2>/dev/null || echo "${TZ:-UTC}"))"
while true; do
  ahora=$(date +%s)
  proxima=$(date -d "today $HORA" +%s)
  if [ "$proxima" -le "$ahora" ]; then
    proxima=$(date -d "tomorrow $HORA" +%s)
  fi
  sleep $((proxima - ahora))
  respaldar.sh || log "El backup terminó con errores (ver arriba)"
done
