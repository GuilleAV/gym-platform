#!/bin/bash
# Funciones compartidas por respaldar.sh y restaurar.sh.

# Los repositorios de restic configurados: el local (siempre) y el externo (si hay).
repositorios() {
  echo "/respaldos"
  if [ -n "${GYM_RESPALDO_EXTERNO:-}" ]; then
    echo "$GYM_RESPALDO_EXTERNO"
  fi
}

# Cómo nombrarlo en el log sin mostrar credenciales ni direcciones completas.
nombre_repo() {
  if [ "$1" = "/respaldos" ]; then echo "local"; else echo "externo"; fi
}

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"; }

# Las listas de bases: el catálogo y una por gimnasio (gym_001, gym_002…). Funciona igual con 2 que con 500.
listar_bases() {
  mysql -h mysql -u "$1" -N -B -e \
    "SELECT schema_name FROM information_schema.schemata
      WHERE schema_name = 'gym_platform' OR schema_name REGEXP '^gym_[0-9]{3,}\$' ORDER BY schema_name"
}
